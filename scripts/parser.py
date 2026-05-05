"""JSONL 解析与数据预处理模块。"""
import json
from dataclasses import dataclass, field
from typing import List, Optional


@dataclass
class MsgSummary:
    target: str
    what: int
    callback: str
    wall_ms: int
    classification: str


@dataclass
class SystemSample:
    timestamp_ms: int
    pss_kb: int = 0
    gc_time_delta_ms: int = 0
    gc_count_delta: int = 0
    thermal_headroom: float = float('nan')
    importance: int = 0


@dataclass
class DispatchRecord:
    record_type: str  # AGGREGATED, SINGLE, KEY_MSG, IDLE, BARRIER_DETECTED
    wall_duration_ms: int
    cpu_duration_ms: int
    count: int
    timestamp: int
    source_hint: Optional[str] = None
    messages: List[MsgSummary] = field(default_factory=list)
    system_sample: Optional[SystemSample] = None


@dataclass
class PendingMsg:
    target: str
    what: int
    when: int
    is_async: bool
    is_barrier: bool
    has_callback: bool = False


@dataclass
class QueueSnapshot:
    timestamp: int
    pending_count: int
    barrier_detected: bool
    barrier_duration_ms: int
    first_pending_blocked_ms: int
    is_polling: bool = True
    pending_messages: List[PendingMsg] = field(default_factory=list)


@dataclass
class DumpFile:
    """一个 dump 文件的完整解析结果。"""
    version: int
    filename: str
    timestamp: int
    record_count: int
    records: List[DispatchRecord] = field(default_factory=list)
    snapshots: List[QueueSnapshot] = field(default_factory=list)


def parse_jsonl(filepath: str) -> DumpFile:
    """解析 JSONL 文件，返回 DumpFile 结构。"""
    result = DumpFile(
        version=0,
        filename=filepath,
        timestamp=0,
        record_count=0,
    )

    with open(filepath, 'r', encoding='utf-8') as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            obj = json.loads(line)
            entry_type = obj.get("type", "")

            if entry_type == "meta":
                result.version = obj.get("version", 0)
                result.timestamp = obj.get("timestamp", 0)
                result.record_count = obj.get("recordCount", 0)
            elif entry_type == "record":
                record = _parse_record(obj)
                result.records.append(record)
            elif entry_type == "snapshot":
                snap = _parse_snapshot(obj)
                result.snapshots.append(snap)

    return result


def _parse_record(obj: dict) -> DispatchRecord:
    messages = []
    for m in obj.get("messages", []):
        messages.append(MsgSummary(
            target=m.get("target", ""),
            what=m.get("what", 0),
            callback=m.get("callback", ""),
            wall_ms=m.get("wallMs", 0),
            classification=m.get("classification", "CUSTOM"),
        ))

    system_sample = None
    ss = obj.get("systemSample")
    if ss:
        system_sample = SystemSample(
            timestamp_ms=ss.get("timestampMs", 0),
            pss_kb=ss.get("pssKb", 0),
            gc_time_delta_ms=ss.get("gcTimeDeltaMs", 0),
            gc_count_delta=ss.get("gcCountDelta", 0),
            thermal_headroom=ss.get("thermalHeadroom", float('nan')),
            importance=ss.get("importance", 0),
        )

    return DispatchRecord(
        record_type=obj.get("recordType", "UNKNOWN"),
        wall_duration_ms=obj.get("wallDurationMs", 0),
        cpu_duration_ms=obj.get("cpuDurationMs", 0),
        count=obj.get("count", 1),
        timestamp=obj.get("timestamp", 0),
        source_hint=obj.get("sourceHint"),
        messages=messages,
        system_sample=system_sample,
    )


def _parse_snapshot(obj: dict) -> QueueSnapshot:
    pending = []
    for pm in obj.get("pendingMessages", []):
        pending.append(PendingMsg(
            target=pm.get("target", ""),
            what=pm.get("what", 0),
            when=pm.get("when", 0),
            is_async=pm.get("isAsync", False),
            is_barrier=pm.get("isBarrier", False),
            has_callback=pm.get("hasCallback", False),
        ))

    return QueueSnapshot(
        timestamp=obj.get("timestamp", 0),
        pending_count=obj.get("pendingCount", 0),
        barrier_detected=obj.get("barrierDetected", False),
        barrier_duration_ms=obj.get("barrierDurationMs", 0),
        first_pending_blocked_ms=obj.get("firstPendingBlockedMs", 0),
        is_polling=obj.get("isPolling", True),
        pending_messages=pending,
    )


def compute_relative_timestamps(dump: DumpFile):
    """将 record 和 snapshot 中的 timestamp 转为相对时间（秒），以第一条记录为 0。"""
    if not dump.records and not dump.snapshots:
        return

    # 找到基准时间
    all_ts = []
    for r in dump.records:
        all_ts.append(r.timestamp)
    for s in dump.snapshots:
        all_ts.append(s.timestamp)
    base = min(all_ts) if all_ts else 0

    for r in dump.records:
        r.timestamp = (r.timestamp - base) / 1000.0  # ms -> s
    for s in dump.snapshots:
        s.timestamp = (s.timestamp - base) / 1000.0
