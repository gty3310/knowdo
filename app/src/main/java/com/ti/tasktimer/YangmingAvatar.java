package com.ti.tasktimer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;

/**
 * 左上角小王阳明头像控制器（v2.11.0）：静态头像换成状态动画。
 *
 * 播放：动画 WebP 走平台原生 AnimatedImageDrawable（API 28+，硬解）；
 * API 26/27 降级为现行静态头像（圆角方裁 avatar_yangming），状态机照常走、
 * 只是画面不动——与 v2.10.0 的观感一致，不算坏。
 *
 * 显示形状（v2.18.0，用户亲定）：圆角方形（圆角半径约为边长的 22%）——
 * 方形动画帧完整显示、不切边（旧圆形裁切会把帽翅与簪子切掉一截）；
 * 裁切轮廓在本类统一出，宿主的描边背景须同为圆角方形、同半径口径。
 *
 * 状态机（口径见 AvatarState 类注释，全部是用户亲定的动作谱）：
 * - base 态：IDLE（静置）或 LISTENING（聊天在场：底部 bar 升起或停在
 *   聊聊页签）。聊天在场由 false→true 时先单播 OPENBOOK 再落 LISTENING。
 * - 用户发送：NOD 单播一次（先点头）→ THINKING 循环保持（等回复）。
 * - 回复到达：TALKING 播约 3.5 秒 → 回 base；回复失败：直接回 base。
 * - 任务落库改动：WRITING 单播一次 → 回 base；任务完成：CLOSEBOOK
 *   单播一次 → 回 base。
 * - 只在主界面可见时真播：不可见期间单播类事件直接丢弃、循环类只记
 *   意图，回前台按意图恢复——不补播、不排队。
 */
public final class YangmingAvatar implements AvatarState.Listener {

    private static final long TALKING_MS = 3500;
    /** API 26/27 静态降级时，单播态用定时器模拟时长后回 base。 */
    private static final long ONCE_FALLBACK_MS = 1400;

    private final Context ctx;
    private final ImageView view;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private AvatarState.State base = AvatarState.State.IDLE;
    /** 当前意图态（循环类）：base 或 THINKING；单播/定时态只是临时盖在上面。 */
    private AvatarState.State hold = AvatarState.State.IDLE;
    private boolean chatPresent;
    private boolean running;
    private int generation;
    private AnimatedImageDrawable currentAnim;

    public YangmingAvatar(Context ctx, ImageView view) {
        this.ctx = ctx;
        this.view = view;
        // 圆角方形裁剪：轮廓圆角矩形＋clipToOutline，描边仍由宿主的背景承担；
        // 半径口径＝边长（短边）的 22%，与宿主描边、静态降级位图三处一致
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline outline) {
                int w = v.getWidth(), h = v.getHeight();
                outline.setRoundRect(0, 0, w, h, Math.min(w, h) * 0.22f);
            }
        });
        view.setClipToOutline(true);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        // 先垫静态头像：动画解码万一失败，头像也不空白（同 v2.10.0 观感）
        view.setImageBitmap(roundedBitmap());
    }

    // ---------------- 宿主生命周期 ----------------

    /** 主界面可见：按当前意图态开播。 */
    public void start() {
        running = true;
        show(hold, Mode.LOOP);
    }

    /** 主界面不可见：停播省电，单播计时一并作废。 */
    public void stop() {
        running = false;
        generation++;
        stopCurrent();
    }

    /** 聊天在场变化（底部 bar 升起/收起、进出聊聊页签统一走这里）。 */
    public void setChatPresent(boolean present) {
        if (present == chatPresent) return;
        chatPresent = present;
        base = present ? AvatarState.State.LISTENING : AvatarState.State.IDLE;
        if (hold != AvatarState.State.THINKING) hold = base;
        if (!running) return;
        if (present) {
            playOnce(AvatarState.State.OPENBOOK, null);
        } else if (hold == base) {
            show(base, Mode.LOOP);
        }
    }

    // ---------------- AvatarState.Listener ----------------

    @Override public void onUserSent() {
        hold = AvatarState.State.THINKING;
        if (!running) return;
        // 先点头再想事（用户原话口径：点发送＝先点头再动笔）
        playOnce(AvatarState.State.NOD, () -> show(hold, Mode.LOOP));
    }

    @Override public void onReplyArrived() {
        hold = base;
        if (!running) return;
        showTimed(AvatarState.State.TALKING, TALKING_MS);
    }

    @Override public void onReplyFailed() {
        hold = base;
        if (!running) return;
        show(base, Mode.LOOP);
    }

    @Override public void onTaskWritten() {
        if (!running) return;
        playOnce(AvatarState.State.WRITING, null);
    }

    @Override public void onTaskCompleted() {
        if (!running) return;
        playOnce(AvatarState.State.CLOSEBOOK, null);
    }

    /** 预留内部 API：laptop/bigbook 等暂无触发点的状态，单播一次后回 base。 */
    @Override public void onPlay(AvatarState.State state) {
        if (!running || state == null) return;
        if (state == AvatarState.State.IDLE || state == AvatarState.State.LISTENING) {
            hold = state;
            show(state, Mode.LOOP);
        } else {
            playOnce(state, null);
        }
    }

    // ---------------- 播放内核 ----------------

    private enum Mode { LOOP, ONCE, TIMED }

    private void show(AvatarState.State state, Mode mode) {
        show(state, mode, 0);
    }

    private void showTimed(AvatarState.State state, long ms) {
        show(state, Mode.TIMED, ms);
    }

    /** 单播一次，结束后回到当前意图态（hold）；after 非空时在回落前先跑它。 */
    private void playOnce(AvatarState.State state, Runnable after) {
        final int gen = ++generation;
        Drawable d = load(state);
        if (d == null) { runAfter(gen, after); return; }
        setDrawable(d);
        if (d instanceof AnimatedImageDrawable) {
            AnimatedImageDrawable anim = (AnimatedImageDrawable) d;
            anim.setRepeatCount(0);
            anim.registerAnimationCallback(new AnimatedImageDrawable.AnimationCallback() {
                @Override public void onAnimationEnd(Drawable drawable) {
                    handler.post(() -> { if (gen == generation) runAfter(gen, after); });
                }
            });
            if (running) anim.start();
        } else {
            // 静态降级：停留一拍模拟单播，然后回落
            handler.postDelayed(() -> { if (gen == generation) runAfter(gen, after); },
                    ONCE_FALLBACK_MS);
        }
    }

    private void runAfter(int gen, Runnable after) {
        if (gen != generation) return;
        if (after != null) after.run();
        else show(hold, Mode.LOOP);
    }

    private void show(AvatarState.State state, Mode mode, long timedMs) {
        final int gen = ++generation;
        Drawable d = load(state);
        if (d == null) return;
        setDrawable(d);
        if (d instanceof AnimatedImageDrawable) {
            AnimatedImageDrawable anim = (AnimatedImageDrawable) d;
            anim.setRepeatCount(mode == Mode.LOOP
                    ? AnimatedImageDrawable.REPEAT_INFINITE : 0);
            if (mode == Mode.TIMED) {
                handler.postDelayed(() -> {
                    if (gen == generation) show(hold, Mode.LOOP);
                }, timedMs);
            }
            if (running) anim.start();
        } else if (mode == Mode.TIMED) {
            handler.postDelayed(() -> {
                if (gen == generation) show(hold, Mode.LOOP);
            }, timedMs);
        }
    }

    private void setDrawable(Drawable d) {
        stopCurrent();
        view.setImageDrawable(d);
        if (d instanceof AnimatedImageDrawable) currentAnim = (AnimatedImageDrawable) d;
    }

    private void stopCurrent() {
        if (currentAnim != null) {
            try { currentAnim.stop(); } catch (Exception ignored) { }
            currentAnim = null;
        }
    }

    /** 按状态取动画资源；API 28+ 解码动画 WebP，低版本回静态头像位图。 */
    private Drawable load(AvatarState.State state) {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                android.graphics.ImageDecoder.Source src =
                        android.graphics.ImageDecoder.createSource(
                                ctx.getResources(), resOf(state));
                return android.graphics.ImageDecoder.decodeDrawable(src);
            } catch (Exception e) {
                return null;
            }
        }
        // API 26/27：静态降级——现行头像圆角方裁位图包成 Drawable
        return new android.graphics.drawable.BitmapDrawable(
                ctx.getResources(), roundedBitmap());
    }

    /** 静态备用头像的圆角方裁（半径＝边长 22%，与动画帧的轮廓裁切同口径）。 */
    private Bitmap roundedBitmap() {
        Bitmap src = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.avatar_yangming);
        int s = Math.min(src.getWidth(), src.getHeight());
        Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(0, 0, s, s, s * 0.22f, s * 0.22f, paint);
        return out;
    }

    private static int resOf(AvatarState.State state) {
        switch (state) {
            case LISTENING: return R.drawable.avatar_anim_listening;
            case THINKING: return R.drawable.avatar_anim_thinking;
            case TALKING: return R.drawable.avatar_anim_talking;
            case OPENBOOK: return R.drawable.avatar_anim_openbook;
            case NOD: return R.drawable.avatar_anim_nod;
            case WRITING: return R.drawable.avatar_anim_writing;
            case LAPTOP: return R.drawable.avatar_anim_laptop;
            case BIGBOOK: return R.drawable.avatar_anim_bigbook;
            case CLOSEBOOK: return R.drawable.avatar_anim_closebook;
            case IDLE:
            default: return R.drawable.avatar_anim_idle;
        }
    }
}
