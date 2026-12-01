/*
 * Copyright (C) 2026 Raimondas Rimkus
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package rkr.simplekeyboard.inputmethod.latin.clipboard;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/**
 * An infinite, pannable and zoomable canvas that holds clipboard note cards at free positions.
 *
 * <p>Gestures: drag on empty space pans the canvas, pinch zooms around the fingers, dragging a
 * card moves it, a tap pastes it and a long press opens the zoom overlay.</p>
 */
public final class ClipboardCanvasView extends FrameLayout {
    /** Width of every note card in dp. */
    public static final float CARD_WIDTH_DP = 200f;
    /** Height of every note card in dp. Cards do not grow; the long-press overlay shows it all. */
    public static final float CARD_HEIGHT_DP = 180f;

    private static final float MIN_SCALE = 0.4f;
    private static final float MAX_SCALE = 2.5f;

    public interface Listener {
        void onNoteTap(View card);

        void onNoteLongPress(View card);

        void onNoteMoved(View card, float xDp, float yDp);
    }

    private final FrameLayout mWorld;
    private final float mDensity;
    private final int mTouchSlop;
    private final Runnable mLongPress;

    private Listener mListener;
    private View mTarget;
    private boolean mDragging;
    private boolean mLongPressed;
    private float mDownX;
    private float mDownY;
    private float mLastX;
    private float mLastY;
    private float mCardX;
    private float mCardY;
    private float mScale = 1f;
    private float mPinchSpan;

    public ClipboardCanvasView(final Context context, final AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        mWorld = new FrameLayout(context);
        mWorld.setPivotX(0f);
        mWorld.setPivotY(0f);
        mWorld.setClipChildren(false);
        mWorld.setClipToPadding(false);
        addView(mWorld, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        mLongPress = () -> {
            if (mTarget != null && !mDragging) {
                mLongPressed = true;
                if (mListener != null) {
                    mListener.onNoteLongPress(mTarget);
                }
            }
        };
    }

    public void setListener(final Listener listener) {
        mListener = listener;
    }

    /** Adds a card at a position expressed in dp on the canvas. */
    public void addNote(final View card, final float xDp, final float yDp) {
        final LayoutParams lp = new LayoutParams((int) (CARD_WIDTH_DP * mDensity),
                (int) (CARD_HEIGHT_DP * mDensity));
        card.setX(xDp * mDensity);
        card.setY(yDp * mDensity);
        mWorld.addView(card, lp);
    }

    public void clearNotes() {
        removeCallbacks(mLongPress);
        mTarget = null;
        mDragging = false;
        mWorld.removeAllViews();
    }

    /** Puts the canvas back at the origin, at 1x zoom. */
    public void resetView() {
        mScale = 1f;
        mWorld.setScaleX(1f);
        mWorld.setScaleY(1f);
        mWorld.setTranslationX(0f);
        mWorld.setTranslationY(0f);
    }

    @Override
    public boolean onTouchEvent(final MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = mLastX = event.getX();
                mDownY = mLastY = event.getY();
                mDragging = false;
                mLongPressed = false;
                mPinchSpan = 0f;
                mTarget = findCard(event.getX(), event.getY());
                if (mTarget != null) {
                    mCardX = mTarget.getX();
                    mCardY = mTarget.getY();
                    removeCallbacks(mLongPress);
                    postDelayed(mLongPress, ViewConfiguration.getLongPressTimeout());
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(mLongPress);
                mTarget = null;
                mDragging = true;
                mPinchSpan = span(event);
                mLastX = event.getX(0);
                mLastY = event.getY(0);
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                // Keep single-finger panning smooth after one finger of a pinch lifts.
                mPinchSpan = 0f;
                mLastX = event.getX(0);
                mLastY = event.getY(0);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (event.getPointerCount() >= 2) {
                    final float currentSpan = span(event);
                    if (mPinchSpan > 0f && currentSpan > 0f) {
                        zoomBy(currentSpan / mPinchSpan,
                                (event.getX(0) + event.getX(1)) / 2f,
                                (event.getY(0) + event.getY(1)) / 2f);
                    }
                    mPinchSpan = currentSpan;
                    mLastX = event.getX(0);
                    mLastY = event.getY(0);
                    mDragging = true;
                    return true;
                }
                final float dx = event.getX() - mDownX;
                final float dy = event.getY() - mDownY;
                if (!mDragging) {
                    if (Math.abs(dx) < mTouchSlop && Math.abs(dy) < mTouchSlop) {
                        return true;
                    }
                    mDragging = true;
                    removeCallbacks(mLongPress);
                }
                if (mTarget != null) {
                    mTarget.setX(mCardX + dx / mScale);
                    mTarget.setY(mCardY + dy / mScale);
                } else {
                    mWorld.setTranslationX(mWorld.getTranslationX() + event.getX() - mLastX);
                    mWorld.setTranslationY(mWorld.getTranslationY() + event.getY() - mLastY);
                }
                mLastX = event.getX();
                mLastY = event.getY();
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(mLongPress);
                if (mDragging) {
                    notifyMoved();
                } else if (!mLongPressed && mTarget != null && mListener != null) {
                    mListener.onNoteTap(mTarget);
                }
                mTarget = null;
                mDragging = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mLongPress);
                if (mDragging) {
                    notifyMoved();
                }
                mTarget = null;
                mDragging = false;
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mLongPress);
        super.onDetachedFromWindow();
    }

    private void notifyMoved() {
        if (mTarget != null && mListener != null) {
            mListener.onNoteMoved(mTarget, mTarget.getX() / mDensity, mTarget.getY() / mDensity);
        }
    }

    private View findCard(final float x, final float y) {
        final float worldX = (x - mWorld.getTranslationX()) / mScale;
        final float worldY = (y - mWorld.getTranslationY()) / mScale;
        for (int i = mWorld.getChildCount() - 1; i >= 0; i--) {
            final View child = mWorld.getChildAt(i);
            if (worldX >= child.getX() && worldX <= child.getX() + child.getWidth()
                    && worldY >= child.getY() && worldY <= child.getY() + child.getHeight()) {
                return child;
            }
        }
        return null;
    }

    private void zoomBy(final float factor, final float focalX, final float focalY) {
        final float newScale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, mScale * factor));
        final float applied = newScale / mScale;
        final float tx = mWorld.getTranslationX();
        final float ty = mWorld.getTranslationY();
        mScale = newScale;
        mWorld.setScaleX(mScale);
        mWorld.setScaleY(mScale);
        mWorld.setTranslationX(focalX - (focalX - tx) * applied);
        mWorld.setTranslationY(focalY - (focalY - ty) * applied);
    }

    private static float span(final MotionEvent event) {
        final float dx = event.getX(0) - event.getX(1);
        final float dy = event.getY(0) - event.getY(1);
        return (float) Math.hypot(dx, dy);
    }
}
