package io.github.chucklesb.tlouremastered;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Project, credit and log cards; every row is a single tappable target. */
final class AboutPanel {
    private final Activity activity;
    private static final int TEXT=0xffe7e9df,MUTED=0xffa6b0a4,ACCENT=0xffc2cf96;
    private AboutPanel(Activity activity){this.activity=activity;}
    static LinearLayout create(Activity a,Runnable logs,Runnable export) {
        return new AboutPanel(a).build(logs,export);
    }
    private String tr(String s){return TlouLanguage.t(activity,s);}
    private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size,int color){
        TextView t=new TextView(activity);t.setText(tr(value));t.setTextSize(size);t.setTextColor(color);return t;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout card(LinearLayout parent,String title){
        LinearLayout l=column();l.setPadding(dp(16),dp(16),dp(16),dp(16));
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xff1b2520);bg.setCornerRadius(dp(14));bg.setStroke(dp(1),0x666d8051);l.setBackground(bg);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(12);parent.addView(l,lp);
        TextView tag=text(title,11,ACCENT);tag.setTypeface(null,Typeface.BOLD);tag.setLetterSpacing(.08f);l.addView(tag);
        return l;
    }
    private void row(LinearLayout parent,String label,String value,Runnable action){
        LinearLayout row=column();
        row.setMinimumHeight(dp(64));
        row.setPadding(dp(4),dp(12),dp(4),dp(12));
        GradientDrawable mask=new GradientDrawable();
        mask.setColor(0xffffffff);
        mask.setCornerRadius(dp(10));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33c2cf96),null,mask));
        TextView heading=text(label,11,MUTED);row.addView(heading);
        TextView description=text(value,13,TEXT);description.setTypeface(null,Typeface.BOLD);
        description.setPadding(0,dp(3),0,0);row.addView(description);
        if(action!=null){
            row.setClickable(true);row.setFocusable(true);
            row.setContentDescription(tr(label)+". "+tr(value));
            row.setOnClickListener(v->action.run());
        }
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(4);parent.addView(row,lp);
    }
    private Runnable url(String value){return ()->{try{activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(value)));}catch(ActivityNotFoundException e){Toast.makeText(activity,value,Toast.LENGTH_LONG).show();}};}
    private LinearLayout build(Runnable logs,Runnable export){
        LinearLayout root=column();
        LinearLayout development=card(root,"DESENVOLVIMENTO");
        row(development,"Este fork","chucklesb/tlou-remastered-android",
            url("https://github.com/chucklesb/tlou-remastered-android"));
        row(development,"Bugs e sugestões","GitHub Issues",
            url("https://github.com/chucklesb/tlou-remastered-android/issues"));
        LinearLayout credits=card(root,"CRÉDITOS");
        row(credits,"Port Android original","erickmendes22/tlou-remastered-android",
            url("https://github.com/erickmendes22/tlou-remastered-android"));
        row(credits,"Port PC original","ravencaio/tlou-remastered-pc",
            url("https://github.com/ravencaio/tlou-remastered-pc"));
        LinearLayout data=card(root,"REGISTROS");
        row(data,"Ver logs","Logs do launcher e do jogo",logs);
        if(export!=null)row(data,"Exportar logs","ZIP com logs e dados do dispositivo",export);
        return root;
    }
}
