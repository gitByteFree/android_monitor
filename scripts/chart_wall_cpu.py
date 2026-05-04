"""Wall vs CPU 对比图 —— 区分"真耗时"与"被抢占/等待"。"""
import mpl_config  # noqa: F401 - configure CJK fonts
import matplotlib.pyplot as plt
import numpy as np
from typing import List

from parser import DispatchRecord


def draw_wall_cpu(records: List[DispatchRecord], output_path: str = "chart_wall_cpu.png"):
    """绘制每条记录的 Wall Duration vs CPU Duration 双柱对比图。"""
    if not records:
        print("无记录可绘制 Wall/CPU 对比图")
        return

    # 过滤出有意义的记录（排除 IDLE 和 BARRIER 的 cpu=0 情况）
    filtered = [r for r in records
                if r.wall_duration_ms > 10 and r.record_type not in ("IDLE",)]

    if not filtered:
        print("无有效数据可绘制 Wall/CPU 对比图")
        return

    # 按 wall 耗时降序排列，取前 30 条
    filtered.sort(key=lambda r: r.wall_duration_ms, reverse=True)
    top = filtered[:30]

    y_labels = []
    wall_vals = []
    cpu_vals = []
    ratios = []
    colors = []

    for i, r in enumerate(top):
        label_parts = [f"#{i + 1}"]
        if r.messages:
            m = r.messages[0]
            cls = m.classification
            label_parts.append(cls)
        label_parts.append(r.record_type[:4])
        y_labels.append(" ".join(label_parts))

        wall_s = r.wall_duration_ms / 1000.0
        cpu_s = r.cpu_duration_ms / 1000.0
        wall_vals.append(wall_s)
        cpu_vals.append(cpu_s)

        ratio = wall_s / max(cpu_s, 0.001)
        ratios.append(ratio)
        # 比值 > 3 = 等待/被抢占
        if ratio > 3:
            colors.append('#E74C3C')  # 红色 = 异常
        elif ratio > 1.5:
            colors.append('#F39C12')  # 黄色 = 偏高
        else:
            colors.append('#27AE60')  # 绿色 = 正常

    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(16, max(8, len(top) * 0.35)),
                                   gridspec_kw={'width_ratios': [3, 1]})

    # 左图：Wall vs CPU 双柱
    x = np.arange(len(top))
    width = 0.35
    bars1 = ax1.barh(x - width / 2, wall_vals, width, label='Wall Duration',
                     color='#3498DB', alpha=0.85)
    bars2 = ax1.barh(x + width / 2, cpu_vals, width, label='CPU Duration',
                     color='#2ECC71', alpha=0.85)

    ax1.set_yticks(x)
    ax1.set_yticklabels(y_labels, fontsize=7, fontfamily='sans-serif')
    ax1.set_xlabel("耗时 (秒)", fontsize=11)
    ax1.set_title("Wall Duration vs CPU Duration (耗时 Top30)", fontsize=13, fontweight='bold')
    ax1.invert_yaxis()
    ax1.legend(fontsize=9)
    ax1.grid(axis='x', alpha=0.3)

    # 对 Wall 值较大的标注
    for i, (w, c) in enumerate(zip(wall_vals, cpu_vals)):
        if w > 2:
            ax1.text(w + 0.1, i, f"W/C={w / max(c, 0.001):.1f}x",
                     va='center', fontsize=7, color='#C0392B')

    # 右图：Wall/CPU 比值柱状图
    ratio_colors = ['#E74C3C' if r > 3 else '#F39C12' if r > 1.5 else '#27AE60'
                    for r in ratios]
    ax2.barh(x, ratios, color=ratio_colors, alpha=0.85, height=0.6)
    ax2.axvline(x=1.5, color='#F39C12', linestyle='--', alpha=0.7, label='1.5x 警戒')
    ax2.axvline(x=3.0, color='#E74C3C', linestyle='--', alpha=0.7, label='3x 异常')
    ax2.set_xlabel("Wall/CPU 比值", fontsize=11)
    ax2.set_title("Wall/CPU 比值", fontsize=13, fontweight='bold')
    ax2.invert_yaxis()
    ax2.legend(fontsize=8)
    ax2.grid(axis='x', alpha=0.3)

    plt.tight_layout()
    plt.savefig(output_path, dpi=150, bbox_inches='tight')
    plt.close()
    print(f"Wall/CPU 对比图已保存: {output_path}")
