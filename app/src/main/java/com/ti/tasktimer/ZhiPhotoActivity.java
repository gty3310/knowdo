package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.util.List;

/**
 * 照片全屏查看（issue #25，设计稿 3.6.3）：墨青黑底、图居中 fitCenter、左右滑
 * 切换、顶部页码、底部删除。入参传 startPhotoId 不传下标（两次渲染之间列表
 * 可能变）。大图未缓存先显示缩略图占位，到后替换；删光自动退出。
 * 返回后 MainActivity.onResume 通知知页照片区就地刷新。
 */
public class ZhiPhotoActivity extends Activity {
    public static final String EXTRA_OWNER_TYPE = "ownerType";
    public static final String EXTRA_OWNER_ID = "ownerId";
    public static final String EXTRA_PHOTO_ID = "photoId";

    private String ownerType, ownerId;
    private List<JSONObject> photos;
    private int idx;
    private ImageView img;
    private TextView pager, centerMsg;
    private GestureDetector gestures;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ownerType = getIntent().getStringExtra(EXTRA_OWNER_TYPE);
        ownerId = getIntent().getStringExtra(EXTRA_OWNER_ID);
        String startId = getIntent().getStringExtra(EXTRA_PHOTO_ID);
        photos = ZhiPhotos.listVisible(this, ownerType, ownerId);
        if (photos.isEmpty()) { finish(); return; }
        idx = 0;
        for (int i = 0; i < photos.size(); i++) {
            if (photos.get(i).optString("id", "").equals(startId)) { idx = i; break; }
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(0x1F, 0x2F, 0x2A));
        img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(img, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        centerMsg = new TextView(this);
        centerMsg.setTextColor(Color.rgb(0xF7, 0xF3, 0xEC));
        centerMsg.setTextSize(15);
        centerMsg.setGravity(Gravity.CENTER);
        centerMsg.setVisibility(View.GONE);
        root.addView(centerMsg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        pager = new TextView(this);
        pager.setTextColor(Color.rgb(0xF7, 0xF3, 0xEC));
        pager.setTextSize(12.5f);
        pager.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams pLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        pLp.topMargin = dp(14);
        root.addView(pager, pLp);

        TextView del = new TextView(this);
        del.setText(Strings.zhiPhotoDel());
        del.setTextColor(Color.rgb(0xF7, 0xF3, 0xEC));
        del.setTextSize(13.5f);
        del.setGravity(Gravity.CENTER);
        del.setPadding(0, dp(16), 0, dp(18));
        FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        dLp.gravity = Gravity.BOTTOM;
        root.addView(del, dLp);
        del.setOnClickListener(v -> confirmDelete());

        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null) return false;
                float dx = e2.getX() - e1.getX();
                if (Math.abs(dx) < dp(48) || Math.abs(vx) < 80) return false;
                if (dx < 0 && idx < photos.size() - 1) { idx++; showCurrent(); return true; }
                if (dx > 0 && idx > 0) { idx--; showCurrent(); return true; }
                return false;
            }
        });
        root.setOnTouchListener((v, ev) -> gestures.onTouchEvent(ev));
        setContentView(root);
        showCurrent();
    }

    private void showCurrent() {
        final JSONObject rec = photos.get(idx);
        final String pid = rec.optString("id", "");
        pager.setText(Strings.zhiPhotoPager(idx + 1, photos.size()));
        centerMsg.setVisibility(View.GONE);
        img.setImageBitmap(null);
        if (ZhiPhotos.ST_MISSING.equals(rec.optString("state", ""))) {
            centerMsg.setText(Strings.zhiPhotoGone());
            centerMsg.setVisibility(View.VISIBLE);
            return;
        }
        // 先用缩略图占位（本地有的话），大图到后替换
        ZhiPhotos.loadThumb(this, pid, new ZhiPhotos.FileCb() {
            @Override public void onFile(String photoId, File f) {
                if (!pid.equals(photoId) || isFinishing()) return;
                if (img.getDrawable() == null) {
                    Bitmap b = decodeForScreen(f);
                    if (b != null) img.setImageBitmap(b);
                }
            }
            @Override public void onFail(String photoId, String why) { }
        });
        ZhiPhotos.loadFull(this, pid, new ZhiPhotos.FileCb() {
            @Override public void onFile(String photoId, File f) {
                if (!pid.equals(photoId) || isFinishing()) return;
                Bitmap b = decodeForScreen(f);
                if (b != null) {
                    img.setImageBitmap(b);
                    centerMsg.setVisibility(View.GONE);
                }
            }
            @Override public void onFail(String photoId, String why) {
                if (!pid.equals(photoId) || isFinishing()) return;
                if (ZhiPhotos.ST_MISSING.equals(why)) {
                    centerMsg.setText(Strings.zhiPhotoGone());
                } else {
                    centerMsg.setText("↻");
                    centerMsg.setOnClickListener(v -> showCurrent());
                }
                centerMsg.setVisibility(View.VISIBLE);
            }
        });
    }

    private void confirmDelete() {
        final JSONObject rec = photos.get(idx);
        final String pid = rec.optString("id", "");
        new AlertDialog.Builder(this)
                .setMessage(Strings.zhiPhotoDelAsk())
                .setPositiveButton(Strings.zhiPhotoDel(), (d, w) -> {
                    ZhiPhotos.deletePhoto(this, pid);
                    Toast.makeText(this, Strings.zhiPhotoDeleted(), Toast.LENGTH_SHORT).show();
                    photos.remove(idx);
                    if (photos.isEmpty()) { finish(); return; }
                    if (idx >= photos.size()) idx = photos.size() - 1;
                    showCurrent();
                })
                .setNegativeButton(Strings.btnCancel(), null)
                .show();
    }

    private Bitmap decodeForScreen(File f) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (o.outWidth <= 0) return null;
            int target = Math.max(getResources().getDisplayMetrics().widthPixels,
                    getResources().getDisplayMetrics().heightPixels);
            o.inSampleSize = PhotoCompress.sampleSize(o.outWidth, o.outHeight, target);
            o.inJustDecodeBounds = false;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (Exception e) {
            return null;
        }
    }
}
