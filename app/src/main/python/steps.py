"""Step Counter abstraction layer for HealthIndia360.

Mirrors every Kotlin Step Counter operation so that calls/modifications on the
Python side reflect directly in Kotlin. No Android imports — desktop-testable.

Kotlin-facing API:
    add_steps(entry_id, steps, date_str, walk_type, time_str) -> dict
    set_stride(stride_m) -> dict
    set_goal(goal) -> dict
    get_distance_km(steps, stride_m) -> dict
    get_daily_summary(entries_json, goal, stride_m) -> dict
    reset_today(entries_json) -> dict
    now_time() -> str
    today_str() -> str

Entry dict keys: id, steps, date, walkType, time, type ("one_off" / "sensor").
"""

from __future__ import annotations

from cache import get_or_compute, clear as cache_clear

import json
from datetime import datetime

# ---------------------------------------------------------------------------
# Constants
# ---------------------------------------------------------------------------

DEFAULT_GOAL = 10000
DEFAULT_STRIDE_M = 0.75
DEFAULT_WALK_TYPE = "casual"

# Stride presets (meters per step)
STRIDE_PRESETS = {
    "short": 0.65,
    "average": 0.75,
    "long": 0.85,
}
STRIDE_PRESET_LABELS = {
    "short": "Short",
    "average": "Average",
    "long": "Long",
    "custom": "Custom",
}

# Walk types -> (calories per step estimate, active minutes per 1000 steps estimate)
# These are deliberately simple, clearly-labelled estimates — not medical advice.
WALK_TYPES = {
    "casual": {"label": "Casual Walk", "cal_per_step": 0.04, "min_per_1000": 11},
    "brisk": {"label": "Brisk Walk", "cal_per_step": 0.06, "min_per_1000": 8},
    "indoor": {"label": "Indoor / Light", "cal_per_step": 0.03, "min_per_1000": 14},
}

MIN_STRIDE_M = 0.30
MAX_STRIDE_M = 1.50
MIN_STEPS = 0
MAX_STEPS = 1_000_000
MIN_GOAL = 100
MAX_GOAL = 100_000


# ---------------------------------------------------------------------------
# Validation
# ---------------------------------------------------------------------------

def validate_steps(steps) -> int:
    """Validate and coerce a step count. Raises ValueError if out of range."""
    try:
        s = int(steps)
    except (TypeError, ValueError):
        raise ValueError(f"Steps must be an integer, got {steps!r}")
    if s < MIN_STEPS or s > MAX_STEPS:
        raise ValueError(f"Steps {s} out of range ({MIN_STEPS}-{MAX_STEPS})")
    return s


def validate_stride(stride_m) -> float:
    """Validate a stride length in meters."""
    try:
        s = float(stride_m)
    except (TypeError, ValueError):
        raise ValueError(f"Stride must be a number, got {stride_m!r}")
    if s < MIN_STRIDE_M or s > MAX_STRIDE_M:
        raise ValueError(f"Stride {s}m out of range ({MIN_STRIDE_M}-{MAX_STRIDE_M}m)")
    return round(s, 2)


def validate_goal(goal) -> int:
    """Validate a daily step goal."""
    try:
        g = int(goal)
    except (TypeError, ValueError):
        raise ValueError(f"Goal must be an integer, got {goal!r}")
    if g < MIN_GOAL or g > MAX_GOAL:
        raise ValueError(f"Goal {g} out of range ({MIN_GOAL}-{MAX_GOAL})")
    return g


def validate_walk_type(walk_type) -> str:
    """Validate a walk-type key."""
    if walk_type not in WALK_TYPES:
        raise ValueError(f"Unknown walk type {walk_type!r}; expected one of {list(WALK_TYPES)}")
    return walk_type


def validate_date(date_str) -> str:
    """Validate a YYYY-MM-DD date string."""
    try:
        datetime.strptime(date_str, "%Y-%m-%d")
    except (TypeError, ValueError):
        raise ValueError(f"Invalid date {date_str!r}; expected YYYY-MM-DD")
    return date_str


def is_valid_stride_preset(preset) -> bool:
    return preset in STRIDE_PRESETS or preset == "custom"


# ---------------------------------------------------------------------------
# Math
# ---------------------------------------------------------------------------

def get_distance_km(steps, stride_m) -> float:
    """Distance in kilometres = steps * stride(m) / 1000."""
    s = validate_steps(steps)
    stride = validate_stride(stride_m)
    return round(s * stride / 1000.0, 3)


def get_distance_breakdown(steps, stride_m) -> dict:
    """Distance as both km and metres."""
    km = get_distance_km(steps, stride_m)
    return {"km": km, "m": int(round(km * 1000.0))}


def calc_calories(steps, walk_type) -> float:
    """Estimated calories burned for steps of a given walk type."""
    s = validate_steps(steps)
    wt = validate_walk_type(walk_type)
    return round(s * WALK_TYPES[wt]["cal_per_step"], 1)


def calc_active_minutes(steps, walk_type) -> int:
    """Estimated active minutes for steps of a given walk type."""
    s = validate_steps(steps)
    wt = validate_walk_type(walk_type)
    return int(round(s / 1000.0 * WALK_TYPES[wt]["min_per_1000"]))


# ---------------------------------------------------------------------------
# Operations (Kotlin-facing)
# ---------------------------------------------------------------------------

def add_steps(entry_id: str, steps, date_str: str, walk_type: str = DEFAULT_WALK_TYPE,
              time_str: str = "") -> dict:
    """Create a validated step entry dict."""
    s = validate_steps(steps)
    validate_date(date_str)
    wt = validate_walk_type(walk_type)
    return {
        "id": entry_id,
        "steps": s,
        "date": date_str,
        "walkType": wt,
        "time": time_str or now_time(),
        "type": "one_off",
    }


def set_stride(stride_m) -> dict:
    """Validate a stride and return the stride config dict."""
    stride = validate_stride(stride_m)
    preset = "custom"
    for name, value in STRIDE_PRESETS.items():
        if abs(value - stride) < 1e-6:
            preset = name
            break
    return {"preset": preset, "strideM": stride}


def set_goal(goal) -> dict:
    """Validate a goal and return it."""
    g = validate_goal(goal)
    return {"goal": g}


def get_daily_summary(entries_json: str, goal, stride_m, date_str: str = None) -> dict:
    """Aggregate today's step entries into a summary dict (cached via LRU)."""
    # Key on the input payload + goal/stride so identical data reuses the last
    # result — mirrors Kotlin ViewCache on hot read views.
    # Full payload + resolved date in the key. The old key ignored the entries'
    # content, so delete-then-add of an equal-length entry showed a stale total.
    key = "st:%s:%s:%s:%s" % (goal, stride_m, date_str or today_str(), entries_json)
    return get_or_compute(key, lambda: _get_daily_summary_compute(entries_json, goal, stride_m, date_str))


def _get_daily_summary_compute(entries_json: str, goal, stride_m, date_str: str = None) -> dict:
    goal = validate_goal(goal)
    stride = validate_stride(stride_m)
    if date_str is None:
        date_str = today_str()
    else:
        validate_date(date_str)

    entries = entries_from_json(entries_json)
    todays = [e for e in entries if e.get("date") == date_str]

    total_steps = sum(int(e.get("steps", 0)) for e in todays)
    distance_km = round(total_steps * stride / 1000.0, 3)
    distance_m = int(round(distance_km * 1000.0))

    calories = 0.0
    minutes = 0
    for e in todays:
        wt = e.get("walkType", DEFAULT_WALK_TYPE)
        if wt not in WALK_TYPES:
            wt = DEFAULT_WALK_TYPE
        s = int(e.get("steps", 0))
        calories += s * WALK_TYPES[wt]["cal_per_step"]
        minutes += s / 1000.0 * WALK_TYPES[wt]["min_per_1000"]

    progress = round(total_steps / goal * 100.0, 1) if goal > 0 else 0.0
    if progress > 100.0:
        progress = 100.0

    return {
        "totalSteps": total_steps,
        "distanceKm": distance_km,
        "distanceM": distance_m,
        "goal": goal,
        "progressPercent": progress,
        "estimatedCalories": round(calories, 1),
        "estimatedMinutes": int(round(minutes)),
        "entryCount": len(todays),
    }


def reset_today(entries_json: str) -> dict:
    """Return entries with today's entries removed."""
    entries = entries_from_json(entries_json)
    today = today_str()
    remaining = [e for e in entries if e.get("date") != today]
    return {"entries": remaining, "removed": len(entries) - len(remaining)}


def entries_to_json(entries: list) -> str:
    return json.dumps(entries)


def entries_from_json(payload: str) -> list:
    if not payload:
        return []
    try:
        data = json.loads(payload)
    except (TypeError, ValueError):
        return []
    if isinstance(data, list):
        return data
    return []


# ---------------------------------------------------------------------------
# Time helpers
# ---------------------------------------------------------------------------

def now_time() -> str:
    return datetime.now().strftime("%H:%M")


def today_str() -> str:
    return datetime.now().strftime("%Y-%m-%d")


# ---------------------------------------------------------------------------
# Stateful tracker (mirrors the Kotlin repository for desktop testing)
# ---------------------------------------------------------------------------

class StepTracker:
    """A small stateful wrapper mirroring the Kotlin StepsRepository."""

    def __init__(self, goal: int = DEFAULT_GOAL, stride_m: float = DEFAULT_STRIDE_M):
        self.goal = validate_goal(goal)
        self.stride_m = validate_stride(stride_m)
        self.entries: list[dict] = []

    def add_steps(self, steps, walk_type: str = DEFAULT_WALK_TYPE) -> dict:
        entry = add_steps(
            _new_id(), steps, today_str(), walk_type, now_time()
        )
        self.entries.append(entry)
        return entry

    def set_stride(self, stride_m) -> dict:
        cfg = set_stride(stride_m)
        self.stride_m = cfg["strideM"]
        return cfg

    def set_goal(self, goal) -> dict:
        cfg = set_goal(goal)
        self.goal = cfg["goal"]
        return cfg

    def reset_today(self) -> int:
        before = len(self.entries)
        self.entries = [e for e in self.entries if e.get("date") != today_str()]
        return before - len(self.entries)

    def summary(self) -> dict:
        return get_daily_summary(entries_to_json(self.entries), self.goal, self.stride_m)


_id_counter = [0]


def _new_id() -> str:
    _id_counter[0] += 1
    return f"step_{_id_counter[0]}_{now_time()}"
