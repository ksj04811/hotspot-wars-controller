package com.example.wifiall;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

final class NetworkAdapter extends BaseAdapter {
    private final Context context;
    private final List<NetworkItem> items = new ArrayList<>();

    NetworkAdapter(Context context) {
        this.context = context;
    }

    void setItems(List<NetworkItem> next) {
        items.clear();
        items.addAll(next);
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public NetworkItem getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Holder holder;
        if (convertView == null) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(12), dp(16), dp(12));
            row.setMinimumHeight(dp(88));
            row.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(0xFFE8F5F3),
                    new ColorDrawable(0xFFFFFFFF),
                    null));

            SignalBarsView signal = new SignalBarsView(context);
            row.addView(signal, new LinearLayout.LayoutParams(dp(40), dp(48)));

            LinearLayout textColumn = new LinearLayout(context);
            textColumn.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams columnParams = new LinearLayout.LayoutParams(0, -2, 1);
            columnParams.leftMargin = dp(10);
            row.addView(textColumn, columnParams);

            TextView name = new TextView(context);
            name.setTextSize(16);
            name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            name.setTextColor(0xFF162D34);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            textColumn.addView(name);

            TextView bssid = new TextView(context);
            bssid.setTextSize(12);
            bssid.setTextColor(0xFF677B82);
            bssid.setSingleLine(true);
            bssid.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams bssidParams = new LinearLayout.LayoutParams(-1, -2);
            bssidParams.topMargin = dp(3);
            textColumn.addView(bssid, bssidParams);

            TextView meta = new TextView(context);
            meta.setTextSize(12);
            meta.setTextColor(0xFF087D74);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            textColumn.addView(meta);

            TextView arrow = new TextView(context);
            arrow.setText("›");
            arrow.setTextSize(28);
            arrow.setTextColor(0xFF9CAEB3);
            arrow.setGravity(Gravity.CENTER);
            row.addView(arrow, new LinearLayout.LayoutParams(dp(22), dp(40)));

            holder = new Holder(signal, name, bssid, meta);
            row.setTag(holder);
            convertView = row;
        } else {
            holder = (Holder) convertView.getTag();
        }

        NetworkItem item = getItem(position);
        holder.signal.setBars(item.bars);
        holder.name.setText(item.displayName());
        holder.bssid.setText(item.bssid.isEmpty() ? "BSSID 정보 없음" : item.bssid);
        holder.meta.setText(item.bandLabel() + " · " + item.scan.level + " dBm · " + item.security.label);
        convertView.setContentDescription(
                item.displayName() + ", 신호 " + item.bars + "칸, "
                        + item.security.label + ", " + item.bssid
                        + ", " + item.scan.level + " 데시벨밀리와트");
        return convertView;
    }

    private int dp(float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static final class Holder {
        final SignalBarsView signal;
        final TextView name;
        final TextView bssid;
        final TextView meta;

        Holder(SignalBarsView signal, TextView name, TextView bssid, TextView meta) {
            this.signal = signal;
            this.name = name;
            this.bssid = bssid;
            this.meta = meta;
        }
    }
}
