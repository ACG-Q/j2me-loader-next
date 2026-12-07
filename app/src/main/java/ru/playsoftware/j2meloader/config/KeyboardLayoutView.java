/*
 *  Copyright 2026 Nikita Shakarun
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package ru.playsoftware.j2meloader.config;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import javax.microedition.lcdui.graphics.CanvasWrapper;
import javax.microedition.lcdui.keyboard.VirtualKeyboard;

@SuppressLint("ViewConstructor")
public class KeyboardLayoutView extends View {
	private final VirtualKeyboard vk;
	private final ProfileModel settings;
	private final RectF screen = new RectF();
	private final RectF virtualScreen = new RectF();
	private final Paint paint = new Paint();
	private final CanvasWrapper graphics = new CanvasWrapper(false);
	private Runnable modifiedListener;

	public KeyboardLayoutView(Context context, VirtualKeyboard vk, ProfileModel settings) {
		super(context);
		this.vk = vk;
		this.settings = settings;
		vk.setView(this);
	}

	public void setOnModifiedListener(Runnable listener) {
		modifiedListener = listener;
	}

	@Override
	protected void onSizeChanged(int w, int h, int oldw, int oldh) {
		super.onSizeChanged(w, h, oldw, oldh);
		updateScreen(w, h);
	}

	private void updateScreen(int w, int h) {
		screen.set(0, 0, w, h);
		computeVirtualScreen(w, h);
		vk.resize(screen, virtualScreen.left, virtualScreen.top,
				virtualScreen.right, virtualScreen.bottom);
	}

	public void refresh() {
		if (getWidth() > 0 && getHeight() > 0) {
			updateScreen(getWidth(), getHeight());
		}
		invalidate();
	}

	private void computeVirtualScreen(int w, int h) {
		int contentWidth = settings.screenWidth;
		int contentHeight = settings.screenHeight;
		if (contentWidth <= 0 || contentHeight <= 0) {
			// 尺寸交给运行时按屏幕比例决定：预览按整块可用区域画
			contentWidth = w;
			contentHeight = h;
		}
		float[] placed = new float[4];
		ru.playsoftware.j2meloader.util.ScreenGeometry.fit(placed, contentWidth, contentHeight,
				w, h, settings.screenScaleType, settings.screenScaleRatio,
				settings.screenGravity);
		float left = placed[2];
		float top = placed[3];
		float width = placed[0];
		float height = placed[1];
		virtualScreen.set(left, top, left + width, top + height);
	}

	@Override
	protected void onDraw(Canvas canvas) {
		super.onDraw(canvas);
		canvas.drawColor(0xFF000000 | settings.screenBackgroundColor);

		paint.setStyle(Paint.Style.FILL);
		paint.setColor(Color.BLACK);
		canvas.drawRect(virtualScreen, paint);

		graphics.bind(canvas);
		vk.paint(graphics);
	}

	@SuppressLint("ClickableViewAccessibility")
	@Override
	public boolean onTouchEvent(MotionEvent event) {
		int index = event.getActionIndex();
		int pointer = event.getPointerId(index);
		switch (event.getActionMasked()) {
			case MotionEvent.ACTION_DOWN:
			case MotionEvent.ACTION_POINTER_DOWN:
				vk.pointerPressed(pointer, event.getX(index), event.getY(index));
				break;
			case MotionEvent.ACTION_MOVE:
				for (int i = 0; i < event.getPointerCount(); i++) {
					vk.pointerDragged(event.getPointerId(i), event.getX(i), event.getY(i));
				}
				if (modifiedListener != null) {
					modifiedListener.run();
				}
				break;
			case MotionEvent.ACTION_UP:
			case MotionEvent.ACTION_POINTER_UP:
				vk.pointerReleased(pointer, event.getX(index), event.getY(index));
				break;
			case MotionEvent.ACTION_CANCEL:
				vk.cancel();
				break;
		}
		invalidate();
		return true;
	}
}
