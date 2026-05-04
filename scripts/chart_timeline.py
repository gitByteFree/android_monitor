"""消息调度时间线图 —— 核心图表，类似 Raster 的光栅图效果。"""
import mpl_config  # noqa: F401 - configure CJK fonts
import matplotlib.pyplot as plt
import matplotlib.patches as mpatches
import numpy as np
from typing import List

from parser import DispatchRecord

# 颜色映射
TYPE_COLORS = {
    "AGGREGATED": "#4A90D9",       # 蓝色 - 正常聚合
    "SINGLE": "#E74C3C",           # 红色 - 单次慢消息
    "KEY_MSG": "#F39C12",          # 黄色 - 关键组件消息
    "IDLE": "#95A5A6",             # 灰色 - IDLE 等待
    "BARRIER_DETECTED": "#E67E22", # 橙色 - Barrier 检测
}


def draw_timeline(records: List[DispatchRecord], output_path: str = "chart_timeline.png"):
    """绘制消息调度时间线图。"""
    if not records:
        print("无记录可绘制时间线图")
        return

    fig, ax = plt.subplots(figsize=(16, max(8, len(records) * 0.25)))

    y_labels = []
    colors = []
    bar_widths = []

    # 按时间排序
    sorted_records = sorted(records, key=lambda r: r.timestamp)

    # 计算相对时间
    base_time = sorted_records[0].timestamp
    start_times = [(r.timestamp - base_time) for r in sorted_records]

    for i, r in enumerate(sorted_records):
        # Y 轴标签
        label_parts = []
        if r.record_type == "AGGREGATED":
            label_parts.append(f"聚合×{r.count}")
        elif r.record_type == "SINGLE":
            label_parts.append("慢消息")
        elif r.record_type == "KEY_MSG":
            if r.messages:
                label_parts.append(f"{r.messages[0].classification}")
        elif r.record_type == "IDLE":
            label_parts.append("IDLE")
        elif r.record_type == "BARRIER_DETECTED":
            label_parts.append("BARRIER!!")

        # 添加关键消息信息
        if r.messages:
            m = r.messages[0]
            short_target = m.target.split(".")[-1] if m.target else "?"
            label_parts.append(f"{short_target}#{m.what}")

        # 耗时标注
        wall_s = r.wall_duration_ms / 1000.0
        label_parts.append(f"{wall_s:.1f}s")

        y_labels.append(" | ".join(label_parts))
        colors.append(TYPE_COLORS.get(r.record_type, "#7F8C8D"))

        # 横条宽度按对数缩放避免长耗时撑坏图表
        width = max(wall_s, 0.05)
        if width > 5:
            width = 5 + np.log10(width / 5) * 2  # 对数压缩超长耗时
        bar_widths.append(width)

    # 水平柱状图（Gantt-like）
    y_pos = range(len(sorted_records))
    bars = ax.barh(y_pos, bar_widths, left=start_times, color=colors,
                   height=0.7, edgecolor='white', linewidth=0.5)

    # 标注实际耗时（对于超过 1s 的关键消息）
    for i, r in enumerate(sorted_records):
        wall_s = r.wall_duration_ms / 1000.0
        if wall_s > 1.0:
            ax.text(start_times[i] + bar_widths[i] + 0.1, i,
                    f"{wall_s:.1f}s",
                    va='center', fontsize=8, color='#E74C3C', fontweight='bold')

    ax.set_yticks(list(y_pos))
    ax.set_yticklabels(y_labels, fontsize=7, fontfamily='sans-serif')
    ax.set_xlabel("相对时间 (秒)", fontsize=11)
    ax.set_title("主线程消息调度时间线", fontsize=14, fontweight='bold')
    ax.invert_yaxis()  # 顶部是最新的
    ax.grid(axis='x', alpha=0.3)

    # 图例
    legend_patches = [mpatches.Patch(color=c, label=label)
                      for label, c in TYPE_COLORS.items()]
    ax.legend(handles=legend_patches, loc='upper right', fontsize=8)

    plt.tight_layout()
    plt.savefig(output_path, dpi=150, bbox_inches='tight')
    plt.close()
    print(f"时间线图已保存: {output_path}")
