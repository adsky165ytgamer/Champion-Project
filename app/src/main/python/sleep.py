"""
Sleep tracker abstraction layer — the Python mirror of the Kotlin ``SleepMath`` object.

Every rounding step uses INTEGER arithmetic (never float rounding, never Python's
banker's ``round``) so this module and the Kotlin fallback return identical numbers.

Kotlin calls these functions through ``SleepBridge``; if Python is still starting
(or unavailable) the bridge uses the Kotlin implementation instead.

Rules
-----
* Overnight sleep: if wake <= bedtime the sleep crossed midnight, so 24h is added.
  Equal times, invalid times and results over 20h are rejected.
* ``dateKey`` is the WAKE-UP date, so overnight sleep counts for the morning you wake.
* Averages round to the nearest 0.5 hr (ties round up).
* Goal is 4.0..12.0 hr in 0.5 hr steps; progress guards against a zero goal.
"""

from __future__ import annotations

import json
import re
import time
import uuid
from datetime import date, timedelta

from cache import get_or_compute, clear as cache_clear

DEFAULT_GOAL_HOURS = 8.0
MIN_GOAL_HOURS = 4.0
MAX_GOAL_HOURS = 12.0
MAX_SLEEP_MINUTES = 20 * 60
MAX_NOTE_LENGTH = 120
DEFAULT_QUALITY = 3
WINDOW_DAYS = 7
DAY_MINUTES = 1440

_TIME_RE = re.compile(r"^([01]\d|2[0-3]):([0-5]\d)$")


# ---------------------------------------------------------------------------
# Time maths
# ---------------------------------------------------------------------------

def _to_minutes(time_str) -> int:
    m = _TIME_RE.match(str(time_str).strip())
    if not m:
        raise ValueError("Time must be HH:mm (24h): %r" % (time_str,))
    return int(m.group(1)) * 60 + int(m.group(2))


def calculate_sleep_minutes(bedtime_str: str, wake_str: str) -> int:
    """Exact minutes slept; handles midnight rollover. Raises ValueError if invalid."""
    bed = _to_minutes(bedtime_str)
    wake = _to_minutes(wake_str)
    if wake == bed:
        raise ValueError("Bedtime and wake-up time are identical")
    minutes = wake - bed if wake > bed else wake + DAY_MINUTES - bed
    if minutes <= 0 or minutes > MAX_SLEEP_MINUTES:
        raise ValueError("Sleep duration out of range: %d min" % minutes)
    return minutes


def round_to_half_hour(minutes: int) -> float:
    """Minutes -> hours rounded to the nearest 0.5 (ties up), integer math only."""
    m = max(0, int(minutes))
    return ((m + 15) // 30) / 2.0


def exact_hours(minutes: int) -> float:
    m = max(0, int(minutes))
    return ((m * 100 + 30) // 60) / 100.0


def validate_goal_hours(goal_hours) -> float:
    try:
        g = float(goal_hours)
    except (TypeError, ValueError):
        return DEFAULT_GOAL_HOURS
    if g != g:  # NaN
        return DEFAULT_GOAL_HOURS
    half = int((g * 2.0 + 0.5) // 1)
    half = max(8, min(24, half))
    return half / 2.0


def _goal_minutes(goal_hours: float) -> int:
    return int(validate_goal_hours(goal_hours) * 60.0)


def _progress_ratio(total_minutes: int, goal_minutes: int) -> float:
    if goal_minutes <= 0:
        return 0.0
    return max(0.0, min(1.0, total_minutes / float(goal_minutes)))


def _consistency_label(entry_count: int, total_minutes: int, goal_minutes: int) -> str:
    if entry_count <= 0 or goal_minutes <= 0:
        return "No Data"
    if total_minutes * 100 < goal_minutes * 85:
        return "Sleep Debt"
    if total_minutes * 100 > goal_minutes * 115:
        return "Rested"
    return "On Target"


# ---------------------------------------------------------------------------
# Entries
# ---------------------------------------------------------------------------

def validate_and_build_entry(entry_dict) -> dict:
    """Validate raw input and return a normalised entry dict (raises ValueError)."""
    if isinstance(entry_dict, str):
        entry_dict = json.loads(entry_dict)
    bedtime = str(entry_dict.get("bedtime", "")).strip()
    wake = str(entry_dict.get("wakeTime", "")).strip()
    minutes = calculate_sleep_minutes(bedtime, wake)

    date_key = str(entry_dict.get("dateKey", "")).strip()
    date.fromisoformat(date_key)  # raises ValueError when malformed

    try:
        quality = int(entry_dict.get("qualityRating", DEFAULT_QUALITY))
    except (TypeError, ValueError):
        quality = DEFAULT_QUALITY
    quality = max(1, min(5, quality))

    entry_type = "routine" if entry_dict.get("entryType") == "routine" else "one_off"

    try:
        updated = int(entry_dict.get("updatedAtEpochMs") or 0)
    except (TypeError, ValueError):
        updated = 0
    if updated <= 0:
        updated = int(time.time() * 1000)

    entry_id = str(entry_dict.get("id") or "").strip() or str(uuid.uuid4())
    note = str(entry_dict.get("note") or "").strip()[:MAX_NOTE_LENGTH]

    return {
        "id": entry_id,
        "dateKey": date_key,
        "bedtime": bedtime,
        "wakeTime": wake,
        "durationMinutes": minutes,
        "qualityRating": quality,
        "entryType": entry_type,
        "note": note,
        "updatedAtEpochMs": updated,
    }


# ---------------------------------------------------------------------------
# Summary
# ---------------------------------------------------------------------------

def get_daily_summary(entries_json: str, date_key: str, goal_hours: float = DEFAULT_GOAL_HOURS) -> str:
    """JSON summary for ``date_key`` (cached; the key holds the WHOLE payload so it can never go stale)."""
    key = "sl:%s:%s:%s" % (date_key, goal_hours, entries_json)
    return get_or_compute(key, lambda: _summary_compute(entries_json, date_key, goal_hours))


def _summary_compute(entries_json: str, date_key: str, goal_hours) -> str:
    goal = validate_goal_hours(goal_hours)
    goal_min = _goal_minutes(goal)
    try:
        entries = json.loads(entries_json) if entries_json else []
    except ValueError:
        entries = []
    if not isinstance(entries, list):
        entries = []

    try:
        window_start = (date.fromisoformat(date_key) - timedelta(days=WINDOW_DAYS - 1)).isoformat()
    except ValueError:
        window_start = date_key

    todays = [e for e in entries if e.get("dateKey") == date_key]
    total = sum(int(e.get("durationMinutes", 0)) for e in todays)

    per_day = {}
    for e in entries:
        dk = e.get("dateKey", "")
        if window_start <= dk <= date_key:
            per_day[dk] = per_day.get(dk, 0) + int(e.get("durationMinutes", 0))
    if per_day:
        s = sum(per_day.values())
        n = len(per_day)
        avg_minutes = (2 * s + n) // (2 * n)   # round-half-up integer mean
    else:
        avg_minutes = 0

    return json.dumps({
        "dateKey": date_key,
        "totalMinutes": total,
        "exactHours": exact_hours(total),
        "roundedHalfHours": round_to_half_hour(total),
        "multiDayAverageHalfHours": round_to_half_hour(avg_minutes),
        "goalHours": goal,
        "progressRatio": _progress_ratio(total, goal_min),
        "entryCount": len(todays),
        "consistencyLabel": _consistency_label(len(todays), total, goal_min),
    })


def clear_cache() -> bool:
    """Mirror Kotlin's ViewCache.clear() on every data mutation."""
    cache_clear()
    return True
