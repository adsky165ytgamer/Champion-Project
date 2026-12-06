"""
Bounded LRU cache for hot computed views — the Python mirror of the Kotlin
``com.healthindia360.app.cache.ViewCache``.

Both layers expose the same contract: cache a derived, read-mostly value under a
cheaply-computed key, invalidate on data mutation, and bound the cache so it
cannot grow unbounded. Kotlin clears its cache on every mutation before
re-refreshing; Python exposes the same ``clear()`` so callers can mirror that.

The cache is intentionally tiny (default 64 entries) — Python summaries are
cheap, so this mainly guards against rapid repeated calls with identical input
during a refresh burst, mirroring Kotlin's recomposition behaviour.
"""

from __future__ import annotations

from collections import OrderedDict
from typing import Callable, TypeVar

_T = TypeVar("_T")

DEFAULT_MAX_ENTRIES = 64


class LruCache:
    """A thread-safe-enough (single-threaded Python runtime) bounded LRU cache."""

    def __init__(self, max_entries: int = DEFAULT_MAX_ENTRIES):
        self._max = max(1, int(max_entries))
        self._d: "OrderedDict[str, object]" = OrderedDict()

    def get_or_compute(self, key: str, block: Callable[[], _T]) -> _T:
        """Return the cached value for ``key`` or compute, store and return it."""
        if key in self._d:
            self._d.move_to_end(key)
            return self._d[key]  # type: ignore[return-value]
        value = block()
        self._d[key] = value
        # Evict LRU-first when over the bound.
        while len(self._d) > self._max:
            self._d.popitem(last=False)
        return value

    def remove(self, key: str) -> None:
        self._d.pop(key, None)

    def clear(self) -> None:
        self._d.clear()


# Module-level shared cache, mirroring Kotlin's ``ViewCache`` singleton.
_cache = LruCache()


def get_or_compute(key: str, block: Callable[[], _T]) -> _T:
    """Shared-cache convenience mirroring Kotlin ``ViewCache.getOrCompute``."""
    return _cache.get_or_compute(key, block)


def remove(key: str) -> None:
    _cache.remove(key)


def clear() -> None:
    """Clear the shared cache — mirror Kotlin's ``ViewCache.clear()`` on mutations."""
    _cache.clear()
