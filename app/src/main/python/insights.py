"""
On-Device Daily Insights engine — Python mirror of Kotlin ``DeterministicInsightsEngine``.

Computes a deterministic 0..100 Readiness/Balance score across the 4 local
trackers (Water, Steps, Exercise, Sleep) and produces 2-3 prioritized,
actionable recommendations with zero external calls and zero multi-day wait.

Uses ``cache.py`` (bounded LRU cache) keyed on the full snapshot JSON so stale
results are never served, and exposes ``clear_cache()`` to mirror Kotlin's
``ViewCache.clear()``.
"""

from __future__ import annotations

import json
from datetime import datetime

from cache import get_or_compute, clear as cache_clear

DEFAULT_WATER_GOAL_ML = 2000
DEFAULT_STEPS_GOAL = 10000
DEFAULT_EXERCISE_GOAL_MIN = 30
DEFAULT_SLEEP_GOAL_HOURS = 8.0


def _clamp_int(val: int, lo: int, hi: int) -> int:
    return max(lo, min(hi, int(val)))


def _safe_int(value, default: int = 0) -> int:
    try:
        return int(value)
    except (TypeError, ValueError):
        return default


def _safe_float(value, default: float = 0.0) -> float:
    try:
        v = float(value)
        return default if v != v else v
    except (TypeError, ValueError):
        return default


def compute_pillar_scores(snapshot: dict) -> dict:
    """Compute integer 0..100 score per wellness pillar with zero-division guards."""
    water_ml = max(0, _safe_int(snapshot.get("waterTotalMl"), 0))
    water_goal = max(0, _safe_int(snapshot.get("waterGoalMl"), DEFAULT_WATER_GOAL_ML))
    water_score = _clamp_int((water_ml * 100) // water_goal, 0, 100) if water_goal > 0 else 0

    steps_total = max(0, _safe_int(snapshot.get("stepsTotal"), 0))
    steps_goal = max(0, _safe_int(snapshot.get("stepsGoal"), DEFAULT_STEPS_GOAL))
    steps_score = _clamp_int((steps_total * 100) // steps_goal, 0, 100) if steps_goal > 0 else 0

    ex_min = max(0, _safe_int(snapshot.get("exerciseMinutes"), 0))
    ex_goal = max(0, _safe_int(snapshot.get("exerciseGoalMinutes"), DEFAULT_EXERCISE_GOAL_MIN))
    routine_count = max(0, _safe_int(snapshot.get("routineCount"), 0))
    if ex_goal > 0:
        ex_base = _clamp_int((ex_min * 100) // ex_goal, 0, 100)
        ex_score = _clamp_int(ex_base + (5 if routine_count > 0 and ex_min > 0 else 0), 0, 100)
    else:
        ex_score = 0

    sleep_min = max(0, _safe_int(snapshot.get("sleepMinutes"), 0))
    sleep_goal_hr = _safe_float(snapshot.get("sleepGoalHours"), DEFAULT_SLEEP_GOAL_HOURS)
    sleep_goal_min = int(sleep_goal_hr * 60.0) if sleep_goal_hr > 0.0 else 0
    if sleep_goal_min > 0 and sleep_min > 0:
        sleep_score = _clamp_int((sleep_min * 100) // sleep_goal_min, 0, 100)
    else:
        sleep_score = 0

    return {
        "water": water_score,
        "steps": steps_score,
        "exercise": ex_score,
        "sleep": sleep_score,
    }


def compute_readiness_score(pillar_scores: dict) -> int:
    """Balanced integer readiness score across all 4 pillars (0..100)."""
    total = (
        pillar_scores.get("water", 0)
        + pillar_scores.get("steps", 0)
        + pillar_scores.get("exercise", 0)
        + pillar_scores.get("sleep", 0)
    )
    return _clamp_int((total + 2) // 4, 0, 100)


def _status_label(score: int, logged_pillars: int) -> str:
    if logged_pillars == 0:
        return "Fresh Start"
    if score >= 80:
        return "Peak Balance"
    if score >= 50:
        return "Steady Momentum"
    return "Building Up"


def _build_recommendations(snapshot: dict, scores: dict) -> list[dict]:
    """Generate 2-3 prioritized, concise, emoji-free actionable recommendations."""
    water_ml = max(0, _safe_int(snapshot.get("waterTotalMl"), 0))
    water_goal = max(1, _safe_int(snapshot.get("waterGoalMl"), DEFAULT_WATER_GOAL_ML))
    steps_total = max(0, _safe_int(snapshot.get("stepsTotal"), 0))
    steps_goal = max(1, _safe_int(snapshot.get("stepsGoal"), DEFAULT_STEPS_GOAL))
    ex_min = max(0, _safe_int(snapshot.get("exerciseMinutes"), 0))
    ex_goal = max(1, _safe_int(snapshot.get("exerciseGoalMinutes"), DEFAULT_EXERCISE_GOAL_MIN))
    routine_count = max(0, _safe_int(snapshot.get("routineCount"), 0))
    sleep_min = max(0, _safe_int(snapshot.get("sleepMinutes"), 0))
    sleep_half = _safe_float(snapshot.get("sleepRoundedHalfHours"), 0.0)
    sleep_avg = _safe_float(snapshot.get("sleepSevenDayAvgHalfHours"), 0.0)
    sleep_goal_hr = _safe_float(snapshot.get("sleepGoalHours"), DEFAULT_SLEEP_GOAL_HOURS)
    if sleep_goal_hr <= 0.0:
        sleep_goal_hr = DEFAULT_SLEEP_GOAL_HOURS

    candidates: list[tuple[int, dict]] = []

    # Water recommendation
    water_rem = max(0, water_goal - water_ml)
    if water_ml == 0:
        candidates.append((
            100 - scores["water"] + 5,
            {
                "id": "rec_water_start",
                "pillar": "water",
                "title": "Start hydration early",
                "guidance": f"Log your first 250 ml glass toward today's {water_goal} ml target.",
                "actionLabel": "Log Water",
                "targetTab": 0,
            },
        ))
    elif water_rem > 0:
        glasses_left = max(1, (water_rem + 249) // 250)
        candidates.append((
            100 - scores["water"],
            {
                "id": "rec_water_topup",
                "pillar": "water",
                "title": "Stay on pace with water",
                "guidance": f"{water_rem} ml remaining ({glasses_left} glasses) to hit your {water_goal} ml goal.",
                "actionLabel": "Log Water",
                "targetTab": 0,
            },
        ))

    # Sleep recommendation
    if sleep_min == 0:
        avg_note = (
            f" Your 7-day average is {sleep_avg:.1f} hr."
            if sleep_avg > 0.0
            else ""
        )
        candidates.append((
            100 - scores["sleep"] + 3,
            {
                "id": "rec_sleep_log",
                "pillar": "sleep",
                "title": "Log last night's rest",
                "guidance": f"Record bedtime and wake-up to track recovery against your {sleep_goal_hr:.1f} hr goal.{avg_note}",
                "actionLabel": "Log Sleep",
                "targetTab": 3,
            },
        ))
    elif sleep_half < sleep_goal_hr - 0.5:
        candidates.append((
            100 - scores["sleep"],
            {
                "id": "rec_sleep_debt",
                "pillar": "sleep",
                "title": "Prioritize recovery tonight",
                "guidance": f"Logged {sleep_half:.1f} hr vs {sleep_goal_hr:.1f} hr goal. Aim to wind down 30 minutes earlier.",
                "actionLabel": "Sleep Settings",
                "targetTab": 3,
            },
        ))

    # Steps recommendation
    steps_rem = max(0, steps_goal - steps_total)
    if steps_total == 0:
        candidates.append((
            100 - scores["steps"] + 2,
            {
                "id": "rec_steps_start",
                "pillar": "steps",
                "title": "Take a short walk break",
                "guidance": f"Add a quick 1,000-step walk to kick off your {steps_goal} step daily target.",
                "actionLabel": "Add Steps",
                "targetTab": 1,
            },
        ))
    elif steps_rem > 0:
        candidates.append((
            100 - scores["steps"],
            {
                "id": "rec_steps_finish",
                "pillar": "steps",
                "title": "Close the step gap",
                "guidance": f"{steps_rem} steps left to reach {steps_goal}. A brisk 10-minute walk adds roughly 1,000 steps.",
                "actionLabel": "Add Steps",
                "targetTab": 1,
            },
        ))

    # Exercise recommendation
    ex_rem = max(0, ex_goal - ex_min)
    if ex_min == 0:
        candidates.append((
            100 - scores["exercise"] + 1,
            {
                "id": "rec_exercise_start",
                "pillar": "exercise",
                "title": "Schedule an active session",
                "guidance": f"Log {ex_goal} minutes of movement or run a saved routine with hydration checkpoints.",
                "actionLabel": "Log Exercise",
                "targetTab": 2,
            },
        ))
    elif ex_rem > 0 or routine_count == 0:
        candidates.append((
            100 - scores["exercise"],
            {
                "id": "rec_exercise_routine",
                "pillar": "exercise",
                "title": "Pair movement with hydration",
                "guidance": (
                    f"{ex_rem} min left for your {ex_goal} min target. Save a routine to track water checkpoints."
                    if ex_rem > 0
                    else "Save your session as a routine to keep hydration checkpoints consistent."
                ),
                "actionLabel": "Open Exercise",
                "targetTab": 2,
            },
        ))

    # Sort descending by deficit priority and keep top 3.
    candidates.sort(key=lambda item: item[0], reverse=True)
    result = []
    for idx, (_, rec) in enumerate(candidates[:3], start=1):
        rec["priority"] = idx
        result.append(rec)

    if not result:
        result = [
            {
                "id": "rec_all_balanced",
                "pillar": "exercise",
                "title": "All four targets reached",
                "guidance": "Water, steps, exercise, and sleep are on target today. Keep the steady rhythm tomorrow.",
                "actionLabel": "View Exercise",
                "targetTab": 2,
                "priority": 1,
            },
            {
                "id": "rec_hydrate_maintain",
                "pillar": "water",
                "title": "Maintain evening hydration",
                "guidance": "Sip small amounts through the evening without disrupting your bedtime window.",
                "actionLabel": "Water Log",
                "targetTab": 0,
                "priority": 2,
            },
        ]
    elif len(result) == 1:
        result.append({
            "id": "rec_sleep_consistency",
            "pillar": "sleep",
            "title": "Keep a consistent sleep window",
            "guidance": "Steady bedtime and wake-up times help lock in your 7-day sleep average.",
            "actionLabel": "View Sleep",
            "targetTab": 3,
            "priority": 2,
        })

    return result


def compute_daily_insights(snapshot_json: str) -> dict:
    """Compute readiness score and actionable recommendations (cached via LRU)."""
    key = "ins:" + (snapshot_json or "{}")
    return get_or_compute(key, lambda: _compute_insights_impl(snapshot_json))


def _compute_insights_impl(snapshot_json: str) -> dict:
    try:
        snapshot = json.loads(snapshot_json) if snapshot_json else {}
    except (TypeError, ValueError):
        snapshot = {}
    if not isinstance(snapshot, dict):
        snapshot = {}

    scores = compute_pillar_scores(snapshot)
    readiness = compute_readiness_score(scores)
    logged_pillars = sum(1 for k in ("water", "steps", "exercise", "sleep") if scores[k] > 0)
    status = _status_label(readiness, logged_pillars)
    recs = _build_recommendations(snapshot, scores)

    if logged_pillars == 0:
        headline = "Log your first water, walk, workout, or sleep entry to unlock tailored guidance."
    elif readiness >= 80:
        headline = "Strong balance across your daily habits today."
    elif recs:
        headline = f"Focus next on {recs[0]['pillar']} to lift today's balance score."
    else:
        headline = "Keep logging across all four pillars for daily insights."

    return {
        "readinessScore": readiness,
        "statusLabel": status,
        "headline": headline,
        "pillarScores": scores,
        "recommendations": recs,
        "generatedAt": datetime.now().strftime("%H:%M"),
    }


def clear_cache() -> bool:
    """Mirror Kotlin ViewCache.clear() on tracker mutations."""
    cache_clear()
    return True
