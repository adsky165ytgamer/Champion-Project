"""Exercise Tracker abstraction layer for HealthIndia360.

Mirrors every Kotlin Exercise Tracker operation so calls/modifications on the
Python side reflect cleanly in Kotlin. No Android imports — desktop-testable.

Kotlin-facing API:
    log_exercise(entry_id, exercise_type, minutes, date_str, time_str, ...) -> dict
    create_routine(routine_id, name, exercise_type, target_minutes, ...) -> dict
    get_daily_summary(entries_json, date_str) -> dict
    reset_today(entries_json) -> dict
    delete_entry(entries_json, entry_id) -> dict
    now_time() -> str
    today_str() -> str

Entry dict keys: id, exerciseType, minutes, date, time, distanceM, intensity,
focus, notes, customName, type ("one_off").
Routine dict keys: id, name, exerciseType, targetMinutes, targetDistanceM,
customName, hydrationPoints, createdAt.
Hydration point dict keys: type, everyMinutes, offsetMinutes, amountMl.
"""

from __future__ import annotations

from cache import get_or_compute, clear as cache_clear

import json
from datetime import datetime

# ---------------------------------------------------------------------------
# Constants
# ---------------------------------------------------------------------------

EXERCISE_TYPES = {
    "running": "Running",
    "walking": "Walking",
    "cycling": "Cycling",
    "strength": "Strength / Bodyweight",
    "yoga": "Yoga / Stretching",
    "custom": "Custom",
}

INTENSITIES = {"low", "moderate", "high"}
FOCUS_OPTIONS = {"mobility", "breathwork", "recovery", "strength", "cardio", "flexibility"}

HYDRATION_TYPES = {"before", "interval", "after"}

MIN_MINUTES = 1
MAX_MINUTES = 1440
MIN_DISTANCE_M = 0.0
MAX_DISTANCE_M = 500000.0
MIN_WATER_ML = 1
MAX_WATER_ML = 5000


# ---------------------------------------------------------------------------
# Validation
# ---------------------------------------------------------------------------

def validate_exercise_type(exercise_type) -> str:
    if exercise_type not in EXERCISE_TYPES:
        raise ValueError(f"Unknown exercise type {exercise_type!r}; expected one of {list(EXERCISE_TYPES)}")
    return exercise_type


def validate_minutes(minutes) -> int:
    try:
        m = int(minutes)
    except (TypeError, ValueError):
        raise ValueError(f"Minutes must be an integer, got {minutes!r}")
    if m < MIN_MINUTES or m > MAX_MINUTES:
        raise ValueError(f"Minutes {m} out of range ({MIN_MINUTES}-{MAX_MINUTES})")
    return m


def validate_distance_m(distance_m):
    """Distance in metres; None/blank means 'not provided'."""
    if distance_m is None or (isinstance(distance_m, str) and distance_m.strip() == ""):
        return None
    try:
        d = float(distance_m)
    except (TypeError, ValueError):
        raise ValueError(f"Distance must be a number, got {distance_m!r}")
    if d < MIN_DISTANCE_M or d > MAX_DISTANCE_M:
        raise ValueError(f"Distance {d}m out of range ({MIN_DISTANCE_M}-{MAX_DISTANCE_M}m)")
    return round(d, 2)


def validate_intensity(intensity):
    if intensity is None or (isinstance(intensity, str) and intensity.strip() == ""):
        return None
    if intensity not in INTENSITIES:
        raise ValueError(f"Unknown intensity {intensity!r}; expected one of {sorted(INTENSITIES)}")
    return intensity


def validate_focus(focus):
    if focus is None or (isinstance(focus, str) and focus.strip() == ""):
        return None
    if focus not in FOCUS_OPTIONS:
        raise ValueError(f"Unknown focus {focus!r}; expected one of {sorted(FOCUS_OPTIONS)}")
    return focus


def validate_date(date_str) -> str:
    try:
        datetime.strptime(date_str, "%Y-%m-%d")
    except (TypeError, ValueError):
        raise ValueError(f"Invalid date {date_str!r}; expected YYYY-MM-DD")
    return date_str


def validate_water_ml(amount_ml) -> int:
    try:
        a = int(amount_ml)
    except (TypeError, ValueError):
        raise ValueError(f"Water amount must be an integer, got {amount_ml!r}")
    if a < MIN_WATER_ML or a > MAX_WATER_ML:
        raise ValueError(f"Water amount {a} out of range ({MIN_WATER_ML}-{MAX_WATER_ML} ml)")
    return a


def validate_hydration_type(htype) -> str:
    if htype not in HYDRATION_TYPES:
        raise ValueError(f"Unknown hydration type {htype!r}; expected one of {sorted(HYDRATION_TYPES)}")
    return htype


def validate_hydration_points(points) -> list:
    """Validate a list of hydration-point dicts."""
    if not points:
        return []
    if not isinstance(points, list):
        raise ValueError("Hydration points must be a list")
    cleaned = []
    for i, p in enumerate(points):
        if not isinstance(p, dict):
            raise ValueError(f"Hydration point {i} must be a dict")
        htype = validate_hydration_type(p.get("type", "before"))
        every = p.get("everyMinutes")
        offset = p.get("offsetMinutes")
        amount = validate_water_ml(p.get("amountMl", 0))
        if every is not None:
            try:
                every = int(every)
            except (TypeError, ValueError):
                raise ValueError(f"Hydration point {i}: everyMinutes must be an integer")
            if every < 1 or every > 1440:
                raise ValueError(f"Hydration point {i}: everyMinutes {every} out of range")
        if offset is not None:
            try:
                offset = int(offset)
            except (TypeError, ValueError):
                raise ValueError(f"Hydration point {i}: offsetMinutes must be an integer")
            if offset < 0 or offset > 1440:
                raise ValueError(f"Hydration point {i}: offsetMinutes {offset} out of range")
        cleaned.append({
            "type": htype,
            "everyMinutes": every,
            "offsetMinutes": offset,
            "amountMl": amount,
        })
    return cleaned


# ---------------------------------------------------------------------------
# Operations (Kotlin-facing)
# ---------------------------------------------------------------------------

def log_exercise(
    entry_id: str,
    exercise_type: str,
    minutes,
    date_str: str,
    time_str: str = "",
    distance_m=None,
    intensity=None,
    focus=None,
    notes: str = "",
    custom_name: str = ""
) -> dict:
    """Create a validated exercise entry dict."""
    et = validate_exercise_type(exercise_type)
    m = validate_minutes(minutes)
    validate_date(date_str)
    dist = validate_distance_m(distance_m)
    inten = validate_intensity(intensity)
    foc = validate_focus(focus)
    return {
        "id": entry_id,
        "exerciseType": et,
        "minutes": m,
        "date": date_str,
        "time": time_str or now_time(),
        "distanceM": dist,
        "intensity": inten,
        "focus": foc,
        "notes": notes or "",
        "customName": custom_name or "",
        "type": "one_off",
    }


def create_routine(
    routine_id: str,
    name: str,
    exercise_type: str,
    target_minutes,
    target_distance_m=None,
    custom_name: str = "",
    hydration_points=None,
    date_str: str = None
) -> dict:
    """Create a validated exercise+hydration routine dict."""
    et = validate_exercise_type(exercise_type)
    m = validate_minutes(target_minutes)
    dist = validate_distance_m(target_distance_m)
    name = (name or "").strip()
    if not name:
        raise ValueError("Routine name must not be empty")
    points = validate_hydration_points(hydration_points or [])
    return {
        "id": routine_id,
        "name": name,
        "exerciseType": et,
        "targetMinutes": m,
        "targetDistanceM": dist,
        "customName": custom_name or "",
        "hydrationPoints": points,
        "createdAt": date_str or today_str(),
    }


def get_daily_summary(entries_json: str, date_str: str = None) -> dict:
    """Aggregate today's exercise entries into a summary dict (cached via LRU)."""
    # Key on the input payload + date so identical data reuses the last result
    # — mirrors Kotlin ViewCache on hot read views.
    key = "ex:%s:%s" % (date_str or today_str(), entries_json)
    return get_or_compute(key, lambda: _get_daily_summary_compute(entries_json, date_str))


def _get_daily_summary_compute(entries_json: str, date_str: str = None) -> dict:
    if date_str is None:
        date_str = today_str()
    else:
        validate_date(date_str)

    entries = entries_from_json(entries_json)
    todays = [e for e in entries if e.get("date") == date_str]

    total_minutes = sum(int(e.get("minutes", 0)) for e in todays)
    total_distance = 0.0
    for e in todays:
        d = e.get("distanceM")
        if d is not None:
            total_distance += float(d)
    total_distance = round(total_distance, 2)

    # Hydration checkpoints from routines logged today (entries carry a routineId)
    hydration_count = sum(1 for e in todays if e.get("routineId"))

    return {
        "totalMinutes": total_minutes,
        "exerciseCount": len(todays),
        "totalDistanceM": total_distance,
        "hydrationCount": hydration_count,
    }


def reset_today(entries_json: str) -> dict:
    """Return entries with today's entries removed."""
    entries = entries_from_json(entries_json)
    today = today_str()
    remaining = [e for e in entries if e.get("date") != today]
    return {"entries": remaining, "removed": len(entries) - len(remaining)}


def delete_entry(entries_json: str, entry_id: str) -> dict:
    """Return entries with the given entry id removed."""
    entries = entries_from_json(entries_json)
    remaining = [e for e in entries if e.get("id") != entry_id]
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


def routines_to_json(routines: list) -> str:
    return json.dumps(routines)


def routines_from_json(payload: str) -> list:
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

class ExerciseTracker:
    """A small stateful wrapper mirroring the Kotlin ExerciseRepository."""

    def __init__(self):
        self.entries: list[dict] = []
        self.routines: list[dict] = []

    def log_exercise(self, exercise_type, minutes, **kwargs) -> dict:
        entry = log_exercise(_new_id(), exercise_type, minutes, today_str(), now_time(), **kwargs)
        self.entries.append(entry)
        return entry

    def create_routine(self, name, exercise_type, target_minutes, **kwargs) -> dict:
        routine = create_routine(_new_id("routine"), name, exercise_type, target_minutes, **kwargs)
        self.routines.append(routine)
        return routine

    def summary(self) -> dict:
        return get_daily_summary(entries_to_json(self.entries))

    def reset_today(self) -> int:
        before = len(self.entries)
        self.entries = [e for e in self.entries if e.get("date") != today_str()]
        return before - len(self.entries)

    def delete_entry(self, entry_id) -> int:
        before = len(self.entries)
        self.entries = [e for e in self.entries if e.get("id") != entry_id]
        return before - len(self.entries)


_id_counter = [0]


def _new_id(prefix: str = "ex") -> str:
    _id_counter[0] += 1
    return f"{prefix}_{_id_counter[0]}_{now_time()}"
