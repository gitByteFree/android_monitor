"""消息来源归属图 —— 按 Handler 模块/来源统计耗时占比。"""
import mpl_config  # noqa: F401 - configure CJK fonts
import matplotlib.pyplot as plt
import numpy as np
from typing import List
from collections import defaultdict

from parser import DispatchRecord


def draw_source_attribution(records: List[DispatchRecord],
                            output_path: str = "chart_source.png"):
    """绘制消息来源归属柱状图（按 target Handler 类名聚合）。"""
    if not records:
        print("无记录可绘制来源归属图")
        return

    # 按 target 聚合 wall 耗时
    target_wall = defaultdict(int)
    target_count = defaultdict(int)

    for r in records:
        if not r.messages:
            continue
        for m in r.messages:
            # 提取简短类名
            short_name = _shorten_target(m.target)
            target_wall[short_name] += m.wall_ms
            target_count[short_name] += 1

    if not target_wall:
        print("无消息数据可绘制来源归属图")
        return

    # 按总耗时排序，取 Top 15
    sorted_items = sorted(target_wall.items(), key=lambda x: x[1], reverse=True)
    top_items = sorted_items[:15]
    top_item_names = set(name for name, _ in top_items)
    other_wall = sum(v for _, v in sorted_items[15:])
    other_count = sum(v for name, v in target_count.items()
                      if _shorten_target(name) not in top_item_names)

    labels = [name for name, _ in top_items]
    wall_values = [w / 1000.0 for _, w in top_items]  # ms -> s
    count_values = [target_count[name] for name, _ in top_items]

    if other_wall > 0:
        labels.append("其他")
        wall_values.append(other_wall / 1000.0)
        count_values.append(other_count)

    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(16, max(8, len(labels) * 0.4)))

    colors = plt.cm.Set3(np.linspace(0, 1, len(labels)))

    # 左图：总耗时柱状图
    bars1 = ax1.barh(range(len(labels)), wall_values, color=colors, alpha=0.85)
    ax1.set_yticks(range(len(labels)))
    ax1.set_yticklabels(labels, fontsize=8, fontfamily='sans-serif')
    ax1.set_xlabel("累计耗时 (秒)", fontsize=11)
    ax1.set_title("消息来源模块耗时分布 (Top 15)", fontsize=13, fontweight='bold')
    ax1.invert_yaxis()
    ax1.grid(axis='x', alpha=0.3)

    for i, (v, c) in enumerate(zip(wall_values, count_values)):
        ax1.text(v + 0.05, i, f"{v:.1f}s ({c}次)", va='center', fontsize=7)

    # 右图：调用次数饼图（合并小块）
    threshold = sum(count_values) * 0.02
    pie_labels = []
    pie_values = []
    pie_colors = []
    other_pie = 0
    for l, v, c in zip(labels, wall_values, colors):
        if v < threshold:
            other_pie += v
        else:
            pie_labels.append(l)
            pie_values.append(v)
            pie_colors.append(c)
    if other_pie > 0:
        pie_labels.append("其他")
        pie_values.append(other_pie)
        pie_colors.append('#CCCCCC')

    wedges, texts, autotexts = ax2.pie(
        pie_values, labels=pie_labels, colors=pie_colors,
        autopct='%1.1f%%', startangle=90, pctdistance=0.8,
        textprops={'fontsize': 7}
    )
    for t in autotexts:
        t.set_fontsize(7)
    ax2.set_title("耗时占比分布", fontsize=13, fontweight='bold')

    plt.tight_layout()
    plt.savefig(output_path, dpi=150, bbox_inches='tight')
    plt.close()
    print(f"来源归属图已保存: {output_path}")


def _shorten_target(full_target: str) -> str:
    """提取简短类名。"""
    if not full_target or full_target == "null":
        return "Barrier(null)"
    parts = full_target.split(".")
    if len(parts) <= 2:
        return full_target
    return ".".join(parts[-2:])
