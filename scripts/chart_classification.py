"""消息分类统计图 —— 按消息类别统计耗时、数量、Wall/CPU 比值。"""
import mpl_config  # noqa: F401 - configure CJK fonts
import matplotlib.pyplot as plt
import numpy as np
from typing import List
from collections import defaultdict

from parser import DispatchRecord


def draw_classification(records: List[DispatchRecord],
                        output_path: str = "chart_classification.png"):
    """绘制按消息分类标签的统计图。"""
    if not records:
        print("无记录可绘制分类统计图")
        return

    # 按分类标签聚合
    cls_wall = defaultdict(int)
    cls_cpu = defaultdict(int)
    cls_count = defaultdict(int)

    for r in records:
        if not r.messages:
            continue
        total_msg_wall = sum(m.wall_ms for m in r.messages)
        for m in r.messages:
            cls = m.classification
            cls_wall[cls] += m.wall_ms
            # 按比例分配记录的 CPU 时间到各消息
            if total_msg_wall > 0:
                cls_cpu[cls] += int(r.cpu_duration_ms * m.wall_ms / total_msg_wall)
            else:
                cls_cpu[cls] += m.wall_ms
            cls_count[cls] += 1

    if not cls_wall:
        print("无消息数据可绘制分类统计图")
        return

    # 按总耗时排序
    sorted_cls = sorted(cls_wall.items(), key=lambda x: x[1], reverse=True)
    labels = [c for c, _ in sorted_cls]
    wall_vals = [w / 1000.0 for _, w in sorted_cls]
    cpu_vals = [cls_cpu[c] / 1000.0 for c in labels]
    counts = [cls_count[c] for c in labels]

    fig, axes = plt.subplots(2, 2, figsize=(14, 10))

    # 左上：分类耗时柱状图
    colors = {
        "ACTIVITY": "#27AE60", "SERVICE": "#2980B9", "BROADCAST": "#8E44AD",
        "VSYNC": "#16A085", "INPUT": "#D35400", "BARRIER": "#E74C3C",
        "IDLE": "#95A5A6", "SYSTEM_H": "#7F8C8D", "CUSTOM": "#3498DB",
        "APP_START": "#2C3E50", "PROVIDER": "#F39C12"
    }
    bar_colors = [colors.get(l, "#BDC3C7") for l in labels]

    ax = axes[0, 0]
    bars = ax.bar(range(len(labels)), wall_vals, color=bar_colors, alpha=0.85)
    ax.set_xticks(range(len(labels)))
    ax.set_xticklabels(labels, fontsize=8, rotation=30, ha='right')
    ax.set_ylabel("累计耗时 (秒)", fontsize=10)
    ax.set_title("消息分类耗时统计", fontsize=12, fontweight='bold')
    ax.grid(axis='y', alpha=0.3)

    for i, (w, cnt) in enumerate(zip(wall_vals, counts)):
        ax.text(i, w + 0.02, f"{cnt}条", ha='center', fontsize=7)

    # 右上：分类 Wall/CPU 比值
    ax = axes[0, 1]
    ratio_vals = []
    for i, label in enumerate(labels):
        cpu = cls_cpu[label] / 1000.0
        wall = wall_vals[i]
        ratio_vals.append(wall / max(cpu, 0.001))

    ratio_colors = ['#E74C3C' if r > 3 else '#F39C12' if r > 1.5 else '#27AE60'
                    for r in ratio_vals]
    ax.bar(range(len(labels)), ratio_vals, color=ratio_colors, alpha=0.85)
    ax.axhline(y=1.5, color='#F39C12', linestyle='--', alpha=0.7, linewidth=1)
    ax.axhline(y=3.0, color='#E74C3C', linestyle='--', alpha=0.7, linewidth=1)
    ax.set_xticks(range(len(labels)))
    ax.set_xticklabels(labels, fontsize=8, rotation=30, ha='right')
    ax.set_ylabel("Wall/CPU 比值", fontsize=10)
    ax.set_title("Wall/CPU 比值按分类 (等待/抢占识别)", fontsize=12, fontweight='bold')
    ax.grid(axis='y', alpha=0.3)

    for i, r in enumerate(ratio_vals):
        ax.text(i, r + 0.1, f"{r:.1f}x", ha='center', fontsize=7)

    # 左下：消息数量分布饼图
    ax = axes[1, 0]
    threshold = sum(counts) * 0.02
    pie_labels = []
    pie_values = []
    pie_colors_filtered = []
    other_total = 0
    for l, v, c in zip(labels, counts, bar_colors):
        if v >= threshold:
            pie_labels.append(f"{l}({v})")
            pie_values.append(v)
            pie_colors_filtered.append(c)
        else:
            other_total += v
    if other_total > 0:
        pie_labels.append(f"其他({other_total})")
        pie_values.append(other_total)
        pie_colors_filtered.append('#BDC3C7')

    ax.pie(pie_values, labels=pie_labels, colors=pie_colors_filtered,
           autopct='%1.1f%%', startangle=90, textprops={'fontsize': 7})
    ax.set_title("消息数量分布", fontsize=12, fontweight='bold')

    # 右下：按记录类型的 Wall 耗时分布
    ax = axes[1, 1]
    type_wall = defaultdict(int)
    type_count = defaultdict(int)
    for r in records:
        type_wall[r.record_type] += r.wall_duration_ms
        type_count[r.record_type] += 1

    type_labels = sorted(type_wall.keys())
    type_wall_vals = [type_wall[t] / 1000.0 for t in type_labels]
    type_counts = [type_count[t] for t in type_labels]
    type_colors = {
        "AGGREGATED": "#4A90D9", "SINGLE": "#E74C3C",
        "KEY_MSG": "#F39C12", "IDLE": "#95A5A6", "BARRIER_DETECTED": "#E67E22"
    }
    tc = [type_colors.get(t, "#BDC3C7") for t in type_labels]

    ax.barh(range(len(type_labels)), type_wall_vals, color=tc, alpha=0.85)
    ax.set_yticks(range(len(type_labels)))
    ax.set_yticklabels(type_labels, fontsize=9)
    ax.set_xlabel("累计耗时 (秒)", fontsize=10)
    ax.set_title("记录类型耗时分布", fontsize=12, fontweight='bold')
    ax.invert_yaxis()
    ax.grid(axis='x', alpha=0.3)

    for i, (w, c) in enumerate(zip(type_wall_vals, type_counts)):
        ax.text(w + 0.05, i, f"{w:.1f}s ({c}条)", va='center', fontsize=8)

    plt.suptitle("消息分类与类型统计总览", fontsize=15, fontweight='bold', y=1.01)
    plt.tight_layout()
    plt.savefig(output_path, dpi=150, bbox_inches='tight')
    plt.close()
    print(f"分类统计图已保存: {output_path}")
