package com.ti.tasktimer;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.util.List;

/**
 * 编辑页照片区（issue #25，设计稿 3.6.1）：区头＋横排缩略图＋「＋」格＋状态小字。
 * 只调 ZhiPhotos 取数/下载，不直接发业务请求；异步回调只重建本区（核对容器
 * 仍 attached 且归属未变），绝不触发整页 renderEdit（设计稿 3.6.4）。
 */
public final class ZhiPhotoStrip {
    public interface Host {
        void onAddClicked(String ownerType, String ownerId);
        void onPhotoClicked(String ownerType, String ownerId, String photoId);
        void onPhotoLongClicked(String ownerType, String ownerId, String photoId);
        void onRetryClicked(String ownerType, String ownerId);
    }

    private final Activity act;
    private final LinearLayout box;
    private final Host host;
    private final String ownerType;
    private final String ownerId;   // null＝条目未保存

    public ZhiPhotoStrip(Activity act, LinearLayout box, Host host,
                         String ownerType, String ownerId) {
        this.act = act;
        this.box = box;
        this.host = host;
        this.ownerType = ownerType;
        this.ownerId = ownerId;
        box.setTag(ownerType + ":" + ownerId);
    }

    private int dp(int v) { return (int) (v * act.getResources().getDisplayMetrics().density + 0.5f); }
    private int inkC() { return Ui.text(act); }
    private int subC() { return Ui.sub(act); }
    private int weakC() { return Ui.dark(act) ? Ui.sub(act) : Color.rgb(154, 167, 159); }
    private int lineC() { return Ui.line(act); }
    private int washC() { return Ui.muted(act); }
    private int redC() { return Ui.accent(act); }

    private TextView tv(String text, float size, int color) {
        TextView v = new TextView(act);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }
    private GradientDrawable roundBg(int fill, int stroke, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }

    public void render() {
        rebuild();
        if (ownerId != null) ZhiPhotos.fetchOwner(act, ownerType, ownerId);
    }

    /** 就地重建本区（归属核对在 ZhiPage 侧做：strip 是当前条目的才会被调到）。 */
    public void refresh() { rebuild(); }

    private void rebuild() {
        box.removeAllViews();
        // 区头：「照 片」＋右侧计数
        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = tv(Strings.zhiPhotoLabel(), 11.5f, weakC());
        label.setLetterSpacing(0.3f);
        head.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        List<JSONObject> photos = ownerId == null ? null : ZhiPhotos.listVisible(act, ownerType, ownerId);
        if (photos != null && !photos.isEmpty()) {
            head.addView(tv(Strings.zhiPhotoCount(photos.size()), 11.5f, weakC()));
        }
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        headLp.topMargin = dp(15);
        headLp.bottomMargin = dp(7);
        box.addView(head, headLp);

        if (ownerId == null) {
            TextView note = tv(Strings.zhiPhotoSaveFirst(), 12.5f, subC());
            box.addView(note);
            return;
        }

        HorizontalScrollView scroll = new HorizontalScrollView(act);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(row);
        box.addView(scroll);

        for (JSONObject rec : photos) row.addView(cell(rec));
        if (photos.size() < ZhiPhotos.MAX_PER_OWNER) row.addView(addCell());

        // 状态小字（设计稿 3.6.1）：一次只出一行，优先级 滞留＞待同步＞暂存/登录＞刷新失败
        ZhiPhotos.Status st = ZhiPhotos.statusFor(act, ownerType, ownerId);
        TextView line = null;
        if (st.parked > 0) {
            line = tv(Strings.zhiPhotoParked(st.parked) + " · " + Strings.zhiPhotoRetry(), 11.5f, redC());
            line.setOnClickListener(v -> host.onRetryClicked(ownerType, ownerId));
        } else if (st.pending > 0) {
            line = tv(Strings.zhiPhotoPending(st.pending), 11.5f, subC());
        } else if (st.cloudParked) {
            line = tv(Strings.zhiPhotoLocalOnly(), 11.5f, subC());
        } else if (st.loginExpired) {
            line = tv(Strings.zhiPhotoLoginExpired(), 11.5f, subC());
        } else if (st.fetchFailed) {
            line = tv(Strings.zhiPhotoFetchFail() + " · " + Strings.zhiPhotoRetry(), 11.5f, subC());
            line.setOnClickListener(v -> host.onRetryClicked(ownerType, ownerId));
        }
        if (line != null) {
            line.setPadding(0, dp(6), 0, 0);
            box.addView(line);
        }
    }

    private View cell(final JSONObject rec) {
        final String pid = rec.optString("id", "");
        final FrameLayout cell = new FrameLayout(act);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(64), dp(64));
        lp.rightMargin = dp(6);
        cell.setLayoutParams(lp);
        cell.setBackground(roundBg(washC(), 0, 10));
        cell.setClipToOutline(true);
        cell.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(10));
            }
        });
        final ImageView img = new ImageView(act);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cell.addView(img, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        String state = rec.optString("state", "");
        if (ZhiPhotos.ST_MISSING.equals(state)) {
            TextView gone = tv(Strings.zhiPhotoGone(), 9, subC());
            gone.setGravity(Gravity.CENTER);
            cell.addView(gone, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        } else {
            ZhiPhotos.loadThumb(act, pid, new ZhiPhotos.FileCb() {
                @Override public void onFile(String photoId, File f) {
                    if (!pid.equals(photoId) || !cell.isAttachedToWindow()) return;
                    Bitmap b = decodeCell(f);
                    if (b != null) img.setImageBitmap(b);
                }
                @Override public void onFail(String photoId, String why) {
                    if (!pid.equals(photoId) || !cell.isAttachedToWindow()) return;
                    if (ZhiPhotos.ST_MISSING.equals(why)) { refresh(); return; }
                    // 下载失败：占位格中央小号 ↻，点击重试（设计稿 3.3 状态表）
                    TextView retry = tv("↻", 16, subC());
                    retry.setGravity(Gravity.CENTER);
                    retry.setTag("retry");
                    if (cell.findViewWithTag("retry") == null) {
                        cell.addView(retry, new FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                    }
                }
            });
        }
        cell.setOnClickListener(v -> host.onPhotoClicked(ownerType, ownerId, pid));
        cell.setOnLongClickListener(v -> {
            host.onPhotoLongClicked(ownerType, ownerId, pid);
            return true;
        });
        return cell;
    }

    private View addCell() {
        TextView plus = tv("＋", 22, inkC());
        plus.setGravity(Gravity.CENTER);
        plus.setBackground(roundBg(Color.TRANSPARENT, lineC(), 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(64), dp(64));
        plus.setLayoutParams(lp);
        plus.setOnClickListener(v -> host.onAddClicked(ownerType, ownerId));
        return plus;
    }

    private Bitmap decodeCell(File f) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (o.outWidth <= 0) return null;
            o.inSampleSize = PhotoCompress.sampleSize(o.outWidth, o.outHeight, 192);
            o.inJustDecodeBounds = false;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (Exception e) {
            return null;
        }
    }
}
