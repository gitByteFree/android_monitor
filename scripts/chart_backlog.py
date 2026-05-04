"""积压趋势图 —— 展示 pending 消息数量及 Barrier 状态随时间变化。"""
import mpl_config  # noqa: F401 - configure CJK fonts
import matplotlib.pyplot as plt
import numpy as np
from typing import List

from parser import QueueSnapshot


def draw_backlog(snapshots: List[QueueSnapshot], output_path: str = "chart_backlog.png"):
    """绘制 pending 消息数量趋势折线图 + Barrier 状态标注。"""
    if not snapshots:
        print("无快照数据可绘制积压趋势图")
        return

    # 按时间排序
    sorted_snaps = sorted(snapshots, key=lambda s: s.timestamp)

    times = [s.timestamp for s in sorted_snaps]
    pending_counts = [s.pending_count for s in sorted_snaps]
    blocked_ms = [s.first_pending_blocked_ms / 1000.0 for s in sorted_snaps]  # 转秒

    fig, ax1 = plt.subplots(figsize=(14, 6))

    # 左 Y 轴：pending 数量
    color_count = '#3498DB'
    ax1.set_xlabel("相对时间 (秒)", fontsize=11)
    ax1.set_ylabel("待调度消息数量", fontsize=11, color=color_count)
    line1 = ax1.plot(times, pending_counts, color=color_count, linewidth=1.5,
                     marker='.', markersize=3, label='Pending 消息数')
    ax1.tick_params(axis='y', labelcolor=color_count)

    # 标注积压阈值线
    ax1.axhline(y=20, color='#F39C12', linestyle='--', alpha=0.6, label='20 条警戒')
    ax1.axhline(y=50, color='#E74C3C', linestyle='--', alpha=0.6, label='50 条严重')

    # 右 Y 轴：第一个消息 Block 时长
    ax2 = ax1.twinx()
    color_block = '#E74C3C'
    ax2.set_ylabel("首个消息 Block 时长 (秒)", fontsize=11, color=color_block)
    line2 = ax2.plot(times, blocked_ms, color=color_block, linewidth=1.0,
                     linestyle=':', marker='x', markersize=3, alpha=0.7,
                     label='Block 时长')
    ax2.tick_params(axis='y', labelcolor=color_block)

    # Barrier 检测高亮
    barrier_regions = []
    in_barrier = False
    barrier_start = None
    for s in sorted_snaps:
        if s.barrier_detected and not in_barrier:
            barrier_start = s.timestamp
            in_barrier = True
        elif not s.barrier_detected and in_barrier:
            barrier_regions.append((barrier_start, s.timestamp))
            in_barrier = False
    if in_barrier:
        barrier_regions.append((barrier_start, sorted_snaps[-1].timestamp))

    for start, end in barrier_regions:
        ax1.axvspan(start, end, alpha=0.15, color='#E67E22')
        mid = (start + end) / 2
        ax1.text(mid, ax1.get_ylim()[1] * 0.95, 'BARRIER',
                 fontsize=9, color='#E67E22', fontweight='bold',
                 ha='center', va='top',
                 bbox=dict(boxstyle='round,pad=0.3', facecolor='#FDEBD0',
                          edgecolor='#E67E22', alpha=0.8))

    # 最大值标注
    max_idx = np.argmax(pending_counts)
    ax1.annotate(f'Max={pending_counts[max_idx]}条',
                 xy=(times[max_idx], pending_counts[max_idx]),
                 xytext=(times[max_idx] + 1, pending_counts[max_idx] + 5),
                 fontsize=9, color='#E74C3C', fontweight='bold',
                 arrowprops=dict(arrowstyle='->', color='#E74C3C'))

    # 合并图例
    lines = line1 + line2
    labels = [l.get_label() for l in lines]
    ax1.legend(lines, labels, loc='upper left', fontsize=8)

    ax1.set_title("消息队列积压趋势 & Barrier 检测", fontsize=14, fontweight='bold')
    ax1.grid(alpha=0.3)

    plt.tight_layout()
    plt.savefig(output_path, dpi=150, bbox_inches='tight')
    plt.close()
    print(f"积压趋势图已保存: {output_path}")
