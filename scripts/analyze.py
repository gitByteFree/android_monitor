#!/usr/bin/env python3
"""
主线程消息监控数据分析工具。

用法:
    python analyze.py <dump_file.jsonl> [output_dir]

示例:
    python analyze.py dump_manual_20260504_120000.jsonl ./output/

输出:
    - chart_timeline.png   消息调度时间线图
    - chart_wall_cpu.png   Wall vs CPU 对比图
    - chart_backlog.png    积压趋势图
    - chart_source.png     来源归属图
    - chart_classification.png 消息分类统计图
    - report.txt           分析报告摘要
"""

import sys
import os
from datetime import datetime

from parser import parse_jsonl, compute_relative_timestamps
from chart_timeline import draw_timeline
from chart_wall_cpu import draw_wall_cpu
from chart_backlog import draw_backlog
from chart_source import draw_source_attribution
from chart_classification import draw_classification


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)

    dump_path = sys.argv[1]
    if not os.path.exists(dump_path):
        print(f"文件不存在: {dump_path}")
        sys.exit(1)

    output_dir = sys.argv[2] if len(sys.argv) > 2 else "./output"
    os.makedirs(output_dir, exist_ok=True)

    print(f"解析文件: {dump_path}")
    dump = parse_jsonl(dump_path)

    # 转换为相对时间
    compute_relative_timestamps(dump)

    print(f"  记录数: {len(dump.records)}")
    print(f"  快照数: {len(dump.snapshots)}")

    # 生成图表
    print("\n生成图表...")
    draw_timeline(dump.records, os.path.join(output_dir, "chart_timeline.png"))
    draw_wall_cpu(dump.records, os.path.join(output_dir, "chart_wall_cpu.png"))
    draw_backlog(dump.snapshots, os.path.join(output_dir, "chart_backlog.png"))
    draw_source_attribution(dump.records, os.path.join(output_dir, "chart_source.png"))
    draw_classification(dump.records, os.path.join(output_dir, "chart_classification.png"))

    # 生成分析报告
    report = generate_report(dump)
    report_path = os.path.join(output_dir, "report.txt")
    with open(report_path, 'w', encoding='utf-8') as f:
        f.write(report)
    print(f"\n分析报告已保存: {report_path}")
    print(report)


def generate_report(dump) -> str:
    """生成文本分析报告。"""
    lines = []
    lines.append("=" * 60)
    lines.append("主线程消息监控分析报告")
    lines.append("=" * 60)
    lines.append(f"数据文件: {dump.filename}")
    lines.append(f"记录版本: {dump.version}")
    lines.append(f"生成时间: {datetime.fromtimestamp(dump.timestamp / 1000).strftime('%Y-%m-%d %H:%M:%S')}")
    lines.append(f"总记录数: {len(dump.records)}")
    lines.append(f"总快照数: {len(dump.snapshots)}")
    lines.append("")

    # 各类型统计
    type_counts = {}
    type_wall = {}
    for r in dump.records:
        t = r.record_type
        type_counts[t] = type_counts.get(t, 0) + 1
        type_wall[t] = type_wall.get(t, 0) + r.wall_duration_ms

    lines.append("--- 记录类型分布 ---")
    for t, c in sorted(type_counts.items(), key=lambda x: x[1], reverse=True):
        total_s = type_wall[t] / 1000.0
        lines.append(f"  {t}: {c} 条, 累计耗时 {total_s:.1f}s")

    # 慢消息统计
    slow_records = [r for r in dump.records if r.wall_duration_ms > 500]
    lines.append(f"\n--- 慢消息统计 (>500ms) ---")
    lines.append(f"  共 {len(slow_records)} 条")
    for r in sorted(slow_records, key=lambda x: x.wall_duration_ms, reverse=True)[:5]:
        wall_s = r.wall_duration_ms / 1000.0
        cpu_s = r.cpu_duration_ms / 1000.0
        cls = r.messages[0].classification if r.messages else "?"
        lines.append(f"  {r.record_type} | {cls} | Wall={wall_s:.2f}s CPU={cpu_s:.2f}s | "
                     f"来源={r.source_hint or '未知'}")

    # Wall/CPU 异常比值
    high_ratio = [r for r in dump.records
                  if r.cpu_duration_ms > 0 and r.wall_duration_ms / max(r.cpu_duration_ms, 1) > 3]
    lines.append(f"\n--- 高 Wall/CPU 比记录 (>3x, 可能等待/被抢占) ---")
    lines.append(f"  共 {len(high_ratio)} 条")
    for r in sorted(high_ratio, key=lambda x: x.wall_duration_ms, reverse=True)[:5]:
        ratio = r.wall_duration_ms / max(r.cpu_duration_ms, 1)
        lines.append(f"  Wall={r.wall_duration_ms / 1000:.2f}s CPU={r.cpu_duration_ms / 1000:.2f}s "
                     f"比值={ratio:.1f}x")

    # Barrier 检测
    barrier_snaps = [s for s in dump.snapshots if s.barrier_detected]
    if barrier_snaps:
        lines.append(f"\n!!! 检测到 Barrier 消息 ({len(barrier_snaps)} 个快照) !!!")
        max_dur = max(s.barrier_duration_ms for s in barrier_snaps) / 1000.0
        lines.append(f"  Barrier 最长持续: {max_dur:.1f}s")
    else:
        lines.append(f"\n未检测到 Barrier 消息")

    # 积压峰值
    if dump.snapshots:
        max_pending = max(s.pending_count for s in dump.snapshots)
        max_blocked = max(s.first_pending_blocked_ms for s in dump.snapshots) / 1000.0
        lines.append(f"\n--- 积压峰值 ---")
        lines.append(f"  最大待调度消息数: {max_pending}")
        lines.append(f"  最大 Block 时长: {max_blocked:.1f}s")

    # 消息分类统计
    cls_wall = {}
    for r in dump.records:
        if r.messages:
            for m in r.messages:
                c = m.classification
                cls_wall[c] = cls_wall.get(c, 0) + m.wall_ms
    lines.append(f"\n--- 消息分类耗时 ---")
    for c, w in sorted(cls_wall.items(), key=lambda x: x[1], reverse=True):
        lines.append(f"  {c}: {w / 1000:.1f}s")

    # 系统状态分析（PSS/GC/温控）
    samples = [r.system_sample for r in dump.records if r.system_sample]
    if samples:
        lines.append(f"\n--- 系统状态 ---")
        latest = samples[-1]
        lines.append(f"  PSS 内存: {latest.pss_kb / 1024:.0f} MB")
        lines.append(f"  GC 耗时增量: {latest.gc_time_delta_ms}ms / {latest.gc_count_delta}次")
        lines.append(f"  温控程度: {latest.thermal_headroom:.2f} (0=正常, 1=严重)")
        lines.append(f"  进程优先级: {latest.importance}")

        # 找出 PSS 增长的样本
        pss_values = [s.pss_kb for s in samples]
        if len(pss_values) >= 2 and pss_values[-1] > pss_values[0] * 1.5:
            lines.append(f"  ⚠ PSS 增长 >50%: {pss_values[0] / 1024:.0f}MB → {pss_values[-1] / 1024:.0f}MB")

        # GC 异常
        high_gc = [s for s in samples if s.gc_time_delta_ms > 100]
        if high_gc:
            lines.append(f"  ⚠ 检测到 {len(high_gc)} 次 GC 耗时 >100ms")

        # 温控
        if latest.thermal_headroom > 0.5:
            lines.append(f"  ⚠ 温控严重，可能触发 CPU 降频")

    # 结论和建议
    lines.append(f"\n--- 初步结论 ---")
    issues = []

    if len(slow_records) > 10:
        issues.append(f"存在较多慢消息（{len(slow_records)}条 >500ms），建议重点排查 TOP 耗时消息的根源")
    if barrier_snaps:
        issues.append("检测到 Barrier 消息未正确移除，此问题会阻塞所有非 async 消息，"
                      "需排查 UI 刷新流程中的 barrier 配对情况")
    if dump.snapshots:
        max_p = max(s.pending_count for s in dump.snapshots)
        if max_p > 50:
            issues.append(f"消息积压严重（峰值 {max_p} 条），需检查是否存在大量重复消息或高频 post")
    high_ratio_count = sum(1 for r in dump.records
                           if r.cpu_duration_ms > 0
                           and r.wall_duration_ms / max(r.cpu_duration_ms, 1) > 3)
    if high_ratio_count > len(dump.records) * 0.3:
        issues.append(f"超过 30% 的记录 Wall/CPU 比值 >3，系统可能存在 CPU 抢占或 IO 阻塞")

    if not issues:
        issues.append("未检测到明显异常，主线程消息调度基本正常")

    for i, issue in enumerate(issues, 1):
        lines.append(f"  {i}. {issue}")

    lines.append("\n" + "=" * 60)
    return "\n".join(lines)


if __name__ == "__main__":
    main()
