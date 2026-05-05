#!/usr/bin/env python3
"""
生成模拟测试数据，用于验证分析脚本。
模拟场景：
  - 正常消息聚合
  - 慢消息（WebView 初始化 10s、JSON 解析 3s）
  - 高频消息积压（50+ 条待处理）
  - Barrier 消息未移除（持续 20s）
  - Service/Broadcast 组件消息被 Block
"""

import json
import os
import random

BASE_TIME = 1714800000000  # 基准时间戳


def write_jsonl(path, entries):
    with open(path, 'w', encoding='utf-8') as f:
        for entry in entries:
            f.write(json.dumps(entry, ensure_ascii=False) + '\n')


def make_meta(record_count):
    return {
        "type": "meta",
        "version": 1,
        "timestamp": BASE_TIME,
        "recordCount": record_count,
    }


def make_msg(target, what, callback, wall_ms, classification):
    return {
        "target": target,
        "what": what,
        "callback": callback,
        "wallMs": wall_ms,
        "classification": classification,
    }


def make_record(record_type, wall_ms, cpu_ms, count, timestamp, messages,
                source_hint=None, system_sample=None):
    r = {
        "type": "record",
        "recordType": record_type,
        "wallDurationMs": wall_ms,
        "cpuDurationMs": cpu_ms,
        "count": count,
        "timestamp": timestamp,
        "messages": messages,
    }
    if source_hint:
        r["sourceHint"] = source_hint
    if system_sample:
        r["systemSample"] = system_sample
    return r


def make_snapshot(timestamp, pending_count, barrier_detected, barrier_dur_ms,
                  first_blocked_ms, pending_msgs, is_polling=True):
    return {
        "type": "snapshot",
        "timestamp": timestamp,
        "pendingCount": pending_count,
        "barrierDetected": barrier_detected,
        "barrierDurationMs": barrier_dur_ms,
        "firstPendingBlockedMs": first_blocked_ms,
        "isPolling": is_polling,
        "pendingMessages": pending_msgs,
    }


def make_pending(target, what, when, is_async=False, is_barrier=False, has_callback=False):
    return {
        "target": target,
        "what": what,
        "when": when,
        "isAsync": is_async,
        "isBarrier": is_barrier,
        "hasCallback": has_callback,
    }


def make_system_sample(pss_kb, gc_time_delta_ms=0, gc_count_delta=0,
                       thermal_headroom=0.0, importance=100):
    return {
        "timestampMs": BASE_TIME,
        "pssKb": pss_kb,
        "gcTimeDeltaMs": gc_time_delta_ms,
        "gcCountDelta": gc_count_delta,
        "thermalHeadroom": thermal_headroom,
        "importance": importance,
    }


def generate():
    entries = []
    t = BASE_TIME

    # ---- 场景 1：正常启动阶段 ----
    entries.append(make_record("AGGREGATED", 120, 100, 8, t,
                               [make_msg("android.app.ActivityThread$H", 100, "", 15, "ACTIVITY"),
                                make_msg("android.app.ActivityThread$H", 110, "", 20, "APP_START"),
                                make_msg("android.app.ActivityThread$H", 145, "", 25, "PROVIDER"),
                                make_msg("com.example.MyHandler", 1, "", 12, "CUSTOM"),
                                make_msg("com.example.MyHandler", 2, "", 10, "CUSTOM"),
                                make_msg("android.view.ViewRootImpl$ViewRootHandler", 0,
                                         "TraversalRunnable", 18, "VSYNC"),
                                make_msg("com.example.MyHandler", 3, "", 8, "CUSTOM"),
                                make_msg("com.example.MyHandler", 4, "", 12, "CUSTOM")],
                               "com.example.MainActivity.onCreate:42"))
    t += 150

    entries.append(make_record("AGGREGATED", 280, 250, 15, t,
                               [make_msg("com.example.DataManager$1", 5, "", 18, "CUSTOM"),
                                make_msg("com.example.DataManager$1", 6, "", 22, "CUSTOM"),
                                make_msg("com.example.DataManager$1", 7, "", 15, "CUSTOM"),
                                make_msg("com.example.NetworkManager$1", 10, "", 25, "CUSTOM"),
                                make_msg("com.example.UIManager$1", 11, "", 30, "CUSTOM"),
                                make_msg("com.example.UIManager$1", 12, "", 20, "CUSTOM"),
                                make_msg("android.view.ViewRootImpl$ViewRootHandler", 0,
                                         "TraversalRunnable", 35, "VSYNC"),
                                make_msg("com.example.MyHandler", 8, "", 10, "CUSTOM"),
                                make_msg("com.example.MyHandler", 9, "", 10, "CUSTOM"),
                                make_msg("com.example.CacheManager$1", 20, "", 28, "CUSTOM"),
                                make_msg("com.example.CacheManager$1", 21, "", 12, "CUSTOM"),
                                make_msg("com.example.DataManager$1", 13, "", 15, "CUSTOM"),
                                make_msg("com.example.DataManager$1", 14, "", 10, "CUSTOM"),
                                make_msg("com.example.MyHandler", 15, "", 15, "CUSTOM"),
                                make_msg("com.example.MyHandler", 16, "", 15, "CUSTOM")],
                               "com.example.DataManager.loadData:88"))
    t += 300

    # ---- 场景 2：慢消息 —— WebView 初始化 10s ----
    entries.append(make_record("SINGLE", 10747, 9800, 1, t,
                               [make_msg("android.webkit.WebViewFactory$1", 0,
                                         "", 10747, "CUSTOM")],
                               "com.example.WebViewManager.initWebView:156"))
    t += 10800

    # ---- 场景 3：IDLE 等待 ----
    entries.append(make_record("IDLE", 230, 0, 0, t, [], None))
    t += 250

    # ---- 场景 4：Service 消息被 Block 很久 ----
    entries.append(make_record("KEY_MSG", 450, 380, 1, t,
                               [make_msg("android.app.ActivityThread$H", 114,
                                         "", 450, "SERVICE")],
                               "com.example.DownloadService.onCreate:33"))
    t += 500

    # ---- 场景 5：普通消息聚合 ----
    entries.append(make_record("AGGREGATED", 310, 290, 12, t,
                               [make_msg("com.example.MyHandler", 30, "", 25, "CUSTOM"),
                                make_msg("com.example.MyHandler", 31, "", 28, "CUSTOM"),
                                make_msg("com.example.MyHandler", 32, "", 22, "CUSTOM"),
                                make_msg("com.example.MyHandler", 33, "", 30, "CUSTOM"),
                                make_msg("android.view.ViewRootImpl$ViewRootHandler", 0,
                                         "TraversalRunnable", 40, "VSYNC"),
                                make_msg("com.example.MyHandler", 34, "", 18, "CUSTOM"),
                                make_msg("com.example.MyHandler", 35, "", 20, "CUSTOM"),
                                make_msg("com.example.MyHandler", 36, "", 25, "CUSTOM"),
                                make_msg("com.example.MyHandler", 37, "", 28, "CUSTOM"),
                                make_msg("com.example.MyHandler", 38, "", 24, "CUSTOM"),
                                make_msg("com.example.MyHandler", 39, "", 22, "CUSTOM"),
                                make_msg("com.example.MyHandler", 40, "", 28, "CUSTOM")],
                               "com.example.FeedAdapter.bindView:67"))
    t += 350

    # ---- 场景 6：慢消息 —— 主线程 JSON 解析 3s ----
    entries.append(make_record("SINGLE", 3277, 3100, 1, t,
                               [make_msg("com.example.JsonParser$1", 50,
                                         "", 3277, "CUSTOM")],
                               "com.example.JsonParser.parseLargeJson:23"))
    t += 3300

    # ---- 场景 7：Broadcast 消息 ----
    entries.append(make_record("KEY_MSG", 180, 150, 1, t,
                               [make_msg("android.app.ActivityThread$H", 113,
                                         "", 180, "BROADCAST")],
                               "com.example.NetworkReceiver.onReceive:12"))
    t += 200

    # ---- 场景 8：BARRIER 检测 & 消息积压 ----
    # 模拟 barrier 消息阻塞，大量消息堆积
    entries.append(make_record("BARRIER_DETECTED", 5000, 50, 45, t,
                               [], None))
    t += 500

    # 模拟 barrier 期间的 queue snapshots
    snapshot_t = t
    for i in range(20):
        pending_msgs = []
        if i == 0:
            # 第一个是 barrier 消息
            pending_msgs.append(make_pending(None, 0, snapshot_t, False, True))
        for j in range(min(5 + i * 3, 50)):
            pending_msgs.append(make_pending(
                f"com.example.QueuedHandler${random.randint(1, 5)}",
                random.randint(100, 200),
                snapshot_t + j * 10,
                random.choice([True, False, False, False]),
                False
            ))

        entries.append(make_snapshot(
            snapshot_t,
            len(pending_msgs),
            True,  # barrier detected
            5000 + i * 1000,
            5000 + i * 1000,
            pending_msgs[:20]
        ))
        snapshot_t += 1000

    # barrier 仍在持续，更多消息堆积
    t += 20000

    # 模拟 barrier 移除后的状态
    for i in range(5):
        entries.append(make_snapshot(
            t + i * 500,
            max(0, 50 - i * 12),
            False,  # barrier 已移除
            0,
            max(0, (50 - i * 12) * 100),
            []
        ))

    t += 3000

    # ---- 场景 9：恢复后的正常消息 ----
    entries.append(make_record("AGGREGATED", 150, 140, 10, t,
                               [make_msg("com.example.MyHandler", 60, "", 15, "CUSTOM"),
                                make_msg("com.example.MyHandler", 61, "", 18, "CUSTOM"),
                                make_msg("android.view.ViewRootImpl$ViewRootHandler", 0,
                                         "TraversalRunnable", 25, "VSYNC"),
                                make_msg("com.example.MyHandler", 62, "", 12, "CUSTOM"),
                                make_msg("com.example.MyHandler", 63, "", 14, "CUSTOM"),
                                make_msg("com.example.MyHandler", 64, "", 16, "CUSTOM"),
                                make_msg("com.example.MyHandler", 65, "", 13, "CUSTOM"),
                                make_msg("com.example.MyHandler", 66, "", 15, "CUSTOM"),
                                make_msg("com.example.MyHandler", 67, "", 11, "CUSTOM"),
                                make_msg("com.example.MyHandler", 68, "", 11, "CUSTOM")],
                               "com.example.MainActivity.onResume:78"))

    # 设置 meta
    entries.insert(0, make_meta(len([e for e in entries if e.get("type") == "record"])))

    return entries


if __name__ == "__main__":
    output_dir = "./test_data"
    os.makedirs(output_dir, exist_ok=True)

    output_path = os.path.join(output_dir, "test_dump_scenario.jsonl")
    entries = generate()
    write_jsonl(output_path, entries)

    print(f"测试数据已生成: {output_path}")
    print(f"  共 {len(entries)} 条（含 meta）")
    print(f"\n模拟场景:")
    print(f"  1. 正常启动消息聚合")
    print(f"  2. WebView 初始化慢消息 (10.7s)")
    print(f"  3. Service 组件消息延迟")
    print(f"  4. JSON 解析慢消息 (3.3s)")
    print(f"  5. Broadcast 组件消息")
    print(f"  6. Barrier 消息检测 + 积压 (20s)")
    print(f"  7. 恢复后正常消息")

    print(f"\n运行分析:")
    print(f"  python analyze.py {output_path} ./output/")
