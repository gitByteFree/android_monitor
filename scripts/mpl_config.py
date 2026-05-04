"""Matplotlib 公共配置，设置 CJK 中文字体支持。"""
import matplotlib.pyplot as plt
import matplotlib.font_manager as fm
import warnings


def configure_chinese_font():
    """自动检测并配置中文字体。使用 font_manager 查找可用的 CJK 字体。"""
    cjk_fonts = []
    for f in fm.fontManager.ttflist:
        name_lower = f.name.lower()
        if any(k in name_lower for k in [
            'ukai cn', 'uming cn',
            'noto sans cjk sc', 'noto sans cjk hk', 'noto sans cjk tc',
            'noto serif cjk sc', 'noto serif cjk hk', 'noto serif cjk tc',
            'wenquanyi', 'simhei', 'simsun', 'microsoft yahei',
        ]):
            if f.name not in cjk_fonts:
                cjk_fonts.append(f.name)

    if cjk_fonts:
        # Set font family to use the CJK font
        font_name = cjk_fonts[0]
        plt.rcParams['font.family'] = 'sans-serif'
        plt.rcParams['font.sans-serif'] = [font_name] + plt.rcParams['font.sans-serif']
        plt.rcParams['axes.unicode_minus'] = False
        return True

    return False


# Auto-configure on import
_configured = configure_chinese_font()
