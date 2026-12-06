"""
Water Tracker — Python abstraction layer (runs inside Android via Chaquopy).

This module is the single source of truth for tracker *logic*:
  - validating times / amounts
  - creating one-off entries
  - generating repeating hourly schedules
  - computing daily totals, glass equivalents and goal progress

Kotlin (Compose UI + Repository) calls into this module through
``PythonBridge.kt``. Every mutation on the Python side is reflected
immediately in Kotlin because Kotlin reads the returned dicts/lists
and re-emits them as StateFlow.

The module has NO Android imports, so it can also be unit-tested on
a desktop with plain ``python3``.
"""

from __future__ import annotations

import json
import re
from datetime import datetime, timedelta

from cache import get_or_compute, remove as cache_remove, clear as cache_clear

# ---------------------------------------------------------------------------
# Constants
# ---------------------------------------------------------------------------

DEFAULT_GOAL_ML = 2000
DEFAULT_GLASS_ML = 250
PRESET_AMOUNTS_ML = [150, 250, 500]
MAX_AMOUNT_ML = 5000
MIN_AMOUNT_ML = 1

_TIME_RE = re.compile(r"^([01]\d|2[0-3]):([0-5]\d)$")


# ---------------------------------------------------------------------------
# Validation helpers
# ---------------------------------------------------------------------------

def is_valid_time(time_str: str) -> bool:
    """Return True if ``time_str`` is a valid 24h ``HH:MM`` string."""
    return bool(time_str and _TIME_RE.match(time_str.strip()))


def parse_time(time_str: str) -> tuple[int, int]:
    """Parse ``HH:MM`` into (hour, minute). Raises ValueError if invalid."""
    if not is_valid_time(time_str):
        raise ValueError(f"Invalid time '{time_str}', expected HH:MM (00:00-23:59)")
    hour, minute = time_str.strip().split(":")
    return int(hour), int(minute)


def time_to_minutes(time_str: str) -> int:
    hour, minute = parse_time(time_str)
    return hour * 60 + minute


def minutes_to_time(minutes: int) -> str:
    minutes = minutes % (24 * 60)
    return f"{minutes // 60:02d}:{minutes % 60:02d}"


def validate_amount(amount_ml) -> int:
    """Coerce/validate an amount in ml. Raises ValueError if out of range."""
    try:
        amount = int(round(float(amount_ml)))
    except (TypeError, ValueError):
        raise ValueError(f"Invalid amount '{amount_ml}', expected a number of ml")
    if amount < MIN_AMOUNT_ML or amount > MAX_AMOUNT_ML:
        raise ValueError(f"Amount {amount} ml out of range ({MIN_AMOUNT_ML}-{MAX_AMOUNT_ML} ml)")
    return amount


def validate_interval(interval_hours) -> int:
    try:
        interval = int(interval_hours)
    except (TypeError, ValueError):
        raise ValueError(f"Invalid interval '{interval_hours}', expected 1-12 hours")
    if interval < 1 or interval > 12:
        raise ValueError("Interval must be between 1 and 12 hours")
    return interval


def validate_goal(goal_ml) -> int:
    try:
        goal = int(round(float(goal_ml)))
    except (TypeError, ValueError):
        raise ValueError(f"Invalid goal '{goal_ml}'")
    if goal < 500 or goal > 10000:
        raise ValueError("Daily goal must be between 500 and 10000 ml")
    return goal


# ---------------------------------------------------------------------------
# Entry factory
# ---------------------------------------------------------------------------

def log_entry(entry_id: str, time_str: str, amount_ml, date_str: str,
              entry_type: str = "one_off", is_drunk: bool = True,
              schedule_id: str | None = None) -> dict:
    """
    Create a single water entry dict.

    ``entry_type`` is ``"one_off"`` or ``"hourly"``.
    Hourly slots start as ``is_drunk=False`` so the user can tap to
    confirm each scheduled drink; one-off logs default to True.
    """
    parse_time(time_str)  # raises if invalid
    amount = validate_amount(amount_ml)
    if entry_type not in ("one_off", "hourly"):
        raise ValueError(f"Unknown entry_type '{entry_type}'")
    return {
        "id": str(entry_id),
        "time": time_str.strip(),
        "amountMl": amount,
        "date": date_str,
        "type": entry_type,
        "isDrunk": bool(is_drunk),
        "scheduleId": schedule_id,
    }


# ---------------------------------------------------------------------------
# Hourly schedule generation
# ---------------------------------------------------------------------------

def generate_hourly_slots(schedule_id: str, start_time: str, end_time: str,
                          interval_hours, amount_ml, date_str: str) -> list[dict]:
    """
    Expand a repeating rule into concrete slots for one day.

    Example: start 08:00, end 20:00, every 2h, 250ml
      -> 08:00, 10:00, 12:00, 14:00, 16:00, 18:00, 20:00
    """
    start_min = time_to_minutes(start_time)
    end_min = time_to_minutes(end_time)
    interval = validate_interval(interval_hours)
    amount = validate_amount(amount_ml)

    if end_min < start_min:
        raise ValueError("End time must be at or after start time")

    slots: list[dict] = []
    current = start_min
    index = 0
    while current <= end_min:
        slots.append(log_entry(
            entry_id=f"{schedule_id}-{index}",
            time_str=minutes_to_time(current),
            amount_ml=amount,
            date_str=date_str,
            entry_type="hourly",
            is_drunk=False,
            schedule_id=schedule_id,
        ))
        current += interval * 60
        index += 1
    return slots


# ---------------------------------------------------------------------------
# Aggregation
# ---------------------------------------------------------------------------

def compute_daily_total(entries: list[dict]) -> int:
    """Sum ml of all *drunk* entries."""
    total = 0
    for e in entries or []:
        if e.get("isDrunk", True):
            try:
                total += int(e.get("amountMl", 0))
            except (TypeError, ValueError):
                continue
    return total


def compute_glasses(total_ml: int, glass_ml: int = DEFAULT_GLASS_ML) -> float:
    if glass_ml <= 0:
        return 0.0
    return round(total_ml / glass_ml, 1)


def progress_percent(total_ml: int, goal_ml: int) -> float:
    if goal_ml <= 0:
        return 0.0
    return min(100.0, round((total_ml / goal_ml) * 100, 1))


def sort_entries(entries: list[dict]) -> list[dict]:
    """Sort by time ascending (stable)."""
    def key(e):
        try:
            return time_to_minutes(e.get("time", "00:00"))
        except ValueError:
            return 24 * 60
    return sorted(entries or [], key=key)


# ---------------------------------------------------------------------------
# JSON (de)serialisation for SharedPreferences persistence
# ---------------------------------------------------------------------------

def entries_to_json(entries: list[dict]) -> str:
    return json.dumps(sort_entries(entries or []))


def entries_from_json(payload: str) -> list[dict]:
    if not payload:
        return []
    try:
        data = json.loads(payload)
        return data if isinstance(data, list) else []
    except (json.JSONDecodeError, TypeError):
        return []


# ---------------------------------------------------------------------------
# Stateful tracker (mirrors Kotlin ViewModel operations 1:1)
# ---------------------------------------------------------------------------

class WaterTracker:
    """
    In-memory tracker used by tests and as documentation of the
    Kotlin ViewModel contract. Kotlin keeps the authoritative list
    in a StateFlow; this class proves the same operations work in
    pure Python.
    """

    def __init__(self, goal_ml: int = DEFAULT_GOAL_ML):
        self.goal_ml = validate_goal(goal_ml)
        self.entries: list[dict] = []
        self._counter = 0

    def _next_id(self, prefix: str = "e") -> str:
        self._counter += 1
        return f"{prefix}-{self._counter}"

    def add_entry(self, time_str: str, amount_ml, date_str: str) -> dict:
        entry = log_entry(self._next_id(), time_str, amount_ml, date_str,
                          entry_type="one_off", is_drunk=True)
        self.entries.append(entry)
        self.entries = sort_entries(self.entries)
        return entry

    def add_hourly_schedule(self, start_time: str, end_time: str,
                            interval_hours, amount_ml, date_str: str) -> list[dict]:
        schedule_id = self._next_id("sched")
        slots = generate_hourly_slots(schedule_id, start_time, end_time,
                                      interval_hours, amount_ml, date_str)
        self.entries.extend(slots)
        self.entries = sort_entries(self.entries)
        return slots

    def toggle_entry(self, entry_id: str) -> dict | None:
        for e in self.entries:
            if e["id"] == entry_id:
                e["isDrunk"] = not e.get("isDrunk", True)
                return e
        return None

    def delete_entry(self, entry_id: str) -> bool:
        before = len(self.entries)
        self.entries = [e for e in self.entries if e["id"] != entry_id]
        return len(self.entries) != before

    def delete_schedule(self, schedule_id: str) -> int:
        before = len(self.entries)
        self.entries = [e for e in self.entries if e.get("scheduleId") != schedule_id]
        return before - len(self.entries)

    def set_goal(self, goal_ml) -> int:
        self.goal_ml = validate_goal(goal_ml)
        return self.goal_ml

    def total_ml(self) -> int:
        return compute_daily_total(self.entries)

    def summary(self) -> dict:
        total = self.total_ml()
        return {
            "totalMl": total,
            "goalMl": self.goal_ml,
            "glasses": compute_glasses(total),
            "progressPercent": progress_percent(total, self.goal_ml),
            "entryCount": len(self.entries),
            "drunkCount": sum(1 for e in self.entries if e.get("isDrunk")),
        }

    def reset_day(self):
        self.entries = []
        self._counter = 0


# ---------------------------------------------------------------------------
# Module-level convenience API used directly by Kotlin via Chaquopy
# ---------------------------------------------------------------------------

def create_hourly_schedule(schedule_id: str, start_time: str, end_time: str,
                           interval_hours, amount_ml, date_str: str) -> list[dict]:
    """Kotlin-facing wrapper around :func:`generate_hourly_slots`."""
    return generate_hourly_slots(schedule_id, start_time, end_time,
                                 interval_hours, amount_ml, date_str)


def daily_summary(entries_json: str, goal_ml) -> dict:
    """Compute a summary dict from a JSON list of entries (cached via LRU)."""
    # Key on the input payload + goal so identical data reuses the last result
    # instead of recomputing — mirrors Kotlin ViewCache on hot read views.
    # The key must contain the WHOLE payload: a length + prefix key returns a stale
    # total when two different lists have the same length (e.g. ticking one slot and
    # unticking another).
    key = "ws:%s:%s" % (goal_ml, entries_json)
    return get_or_compute(key, lambda: _daily_summary_compute(entries_json, goal_ml))


def _daily_summary_compute(entries_json: str, goal_ml) -> dict:
    entries = entries_from_json(entries_json)
    goal = validate_goal(goal_ml)
    total = compute_daily_total(entries)
    return {
        "totalMl": total,
        "goalMl": goal,
        "glasses": compute_glasses(total),
        "progressPercent": progress_percent(total, goal),
        "entryCount": len(entries),
        "drunkCount": sum(1 for e in entries if e.get("isDrunk")),
    }


def now_time() -> str:
    """Current local time as HH:MM (used for the 'Now' shortcut)."""
    return datetime.now().strftime("%H:%M")


def today_str() -> str:
    """Current local date as YYYY-MM-DD."""
    return datetime.now().strftime("%Y-%m-%d")
