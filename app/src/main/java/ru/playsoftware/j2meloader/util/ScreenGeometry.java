package ru.playsoftware.j2meloader.util;

/**
 * 虚拟屏幕在真实显示区域里的缩放与定位：唯一实现。
 *
 * 以前游戏画面（{@code javax.microedition.lcdui.Canvas#updateSize}）和
 * 配置页预览（{@code config.KeyboardLayoutView#computeVirtualScreen}）各写了一套
 * "怎么缩、缩完摆哪"的算法，参数含义和边界处理不一致，于是出现"设置里看是居中的、
 * 进游戏却贴左上"这种事。现在两边都调这里。
 */
public final class ScreenGeometry {

	/** 不缩放：按虚拟尺寸原样摆放 */
	public static final int SCALE_NONE = 0;
	/** 等比缩放到装得下 */
	public static final int SCALE_FIT = 1;
	/** 拉伸铺满（不保持比例） */
	public static final int SCALE_STRETCH = 2;

	public static final int GRAVITY_LEFT = 0;
	public static final int GRAVITY_TOP = 1;
	public static final int GRAVITY_CENTER = 2;
	public static final int GRAVITY_RIGHT = 3;
	public static final int GRAVITY_BOTTOM = 4;

	private ScreenGeometry() {
	}

	/**
	 * @param out 长度 4 的数组，依次写入 onWidth, onHeight, onX, onY
	 */
	public static void fit(float[] out, int contentWidth, int contentHeight,
						  int availWidth, int availHeight,
						  int scaleType, int scaleRatio, int gravity) {
		if (contentWidth <= 0 || contentHeight <= 0 || availWidth <= 0 || availHeight <= 0) {
			out[0] = contentWidth;
			out[1] = contentHeight;
			out[2] = 0;
			out[3] = 0;
			return;
		}
		float onWidth;
		float onHeight;
		switch (scaleType) {
			case SCALE_STRETCH:
				onWidth = availWidth;
				onHeight = availHeight;
				break;
			case SCALE_FIT: {
				float scale = Math.min((float) availWidth / contentWidth,
						(float) availHeight / contentHeight);
				onWidth = contentWidth * scale;
				onHeight = contentHeight * scale;
				break;
			}
			default:
			case SCALE_NONE:
				onWidth = contentWidth;
				onHeight = contentHeight;
				break;
		}

		float ratio = scaleRatio <= 0 || scaleRatio > 100 ? 1f : scaleRatio / 100f;
		onWidth *= ratio;
		onHeight *= ratio;

		float onX;
		float onY;
		switch (gravity) {
			case GRAVITY_LEFT:
				onX = 0;
				onY = (availHeight - onHeight) / 2f;
				break;
			case GRAVITY_RIGHT:
				onX = availWidth - onWidth;
				onY = (availHeight - onHeight) / 2f;
				break;
			case GRAVITY_BOTTOM:
				onX = (availWidth - onWidth) / 2f;
				onY = availHeight - onHeight;
				break;
			case GRAVITY_CENTER:
				onX = (availWidth - onWidth) / 2f;
				onY = (availHeight - onHeight) / 2f;
				break;
			case GRAVITY_TOP:
			default:
				onX = (availWidth - onWidth) / 2f;
				onY = 0;
				break;
		}

		out[0] = onWidth;
		out[1] = onHeight;
		out[2] = onX;
		out[3] = onY;
	}
}
