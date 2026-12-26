package com.lumalink.transfer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.lumalink.transfer.core.StoredFile;

import java.util.ArrayList;
import java.util.List;

/** 收到的文件列表适配器：类型色块 + 文件名 + 大小/时间。 */
public final class FileListAdapter extends BaseAdapter {
    private final LayoutInflater inflater;
    private final List<StoredFile> items = new ArrayList<StoredFile>();

    public FileListAdapter(Context ctx) {
        this.inflater = LayoutInflater.from(ctx);
    }

    public void setItems(List<StoredFile> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public StoredFile getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Holder h;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_file, parent, false);
            h = new Holder();
            h.badge = (TextView) convertView.findViewById(R.id.badge);
            h.name = (TextView) convertView.findViewById(R.id.fileName);
            h.meta = (TextView) convertView.findViewById(R.id.fileMeta);
            convertView.setTag(h);
        } else {
            h = (Holder) convertView.getTag();
        }
        StoredFile f = items.get(position);
        String kind = f.kind();
        h.badge.setText(kindLabel(kind));
        h.badge.setBackgroundResource(kindBg(kind));
        h.name.setText(f.name);
        h.meta.setText(formatSize(f.size) + " · " + formatTime(f.mtime) + " · 确定键打开 / 安装");
        return convertView;
    }

    private static final class Holder {
        TextView badge;
        TextView name;
        TextView meta;
    }

    static String kindLabel(String kind) {
        if ("apk".equals(kind)) return "APK";
        if ("video".equals(kind)) return "视频";
        if ("image".equals(kind)) return "图片";
        if ("audio".equals(kind)) return "音频";
        if ("archive".equals(kind)) return "压缩";
        if ("doc".equals(kind)) return "文档";
        return "文件";
    }

    static int kindBg(String kind) {
        if ("apk".equals(kind)) return R.drawable.badge_apk;
        if ("video".equals(kind)) return R.drawable.badge_video;
        if ("image".equals(kind)) return R.drawable.badge_image;
        if ("audio".equals(kind)) return R.drawable.badge_audio;
        if ("archive".equals(kind)) return R.drawable.badge_archive;
        if ("doc".equals(kind)) return R.drawable.badge_doc;
        return R.drawable.badge_file;
    }

    public static String formatSize(long n) {
        if (n < 1024) return n + " B";
        double v = n;
        String[] units = {"KB", "MB", "GB", "TB"};
        int i = -1;
        do {
            v /= 1024.0;
            i++;
        } while (v >= 1024.0 && i < units.length - 1);
        if (v >= 100) return String.format("%.0f %s", v, units[i]);
        return String.format("%.1f %s", v, units[i]);
    }

    public static String formatTime(long ms) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(ms);
        java.util.Calendar now = java.util.Calendar.getInstance();
        String hm = two(c.get(java.util.Calendar.HOUR_OF_DAY)) + ":" + two(c.get(java.util.Calendar.MINUTE));
        if (c.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)
                && c.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR)) {
            return "今天 " + hm;
        }
        if (c.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)) {
            return (c.get(java.util.Calendar.MONTH) + 1) + "月" + c.get(java.util.Calendar.DAY_OF_MONTH) + "日 " + hm;
        }
        return c.get(java.util.Calendar.YEAR) + "-" + two(c.get(java.util.Calendar.MONTH) + 1) + "-"
                + two(c.get(java.util.Calendar.DAY_OF_MONTH));
    }

    private static String two(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }
}