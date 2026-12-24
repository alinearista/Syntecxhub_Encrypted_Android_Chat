package com.syntecxhub.securechat;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import org.json.JSONObject;
import java.net.URI;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;

/** Single-activity prototype. IO, KDF and crypto run off the main thread. */
public class MainActivity extends Activity {
    private static final int P = 0xfff3f7f5, INK = 0xff16372f, MUTED = 0xff56746b,
            GREEN = 0xff15755d, WHITE = 0xffffffff, BORDER = 0xffd7e3df;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private final DateFormat timeFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
    private History history;
    private KeyVault vault;
    private LinearLayout root, messages;
    private ScrollView scroll;
    private EditText server, room, nickname, passphrase, composer;
    private CheckBox remember;
    private TextView status;
    private Button join, restore, send;
    private volatile int generation = 0;
    private volatile boolean destroyed = false;
    private Session active; // Owned exclusively by worker thread.
    private String previousServer = "http://10.0.2.2:8765", previousRoom = "", previousNick = "";

    static final class Session {
        final int token;
        final String room, name;
        final byte[] key;
        final RelayClient relay;
        long cursor;
        int rejected;
        Session(int token, String room, String name, byte[] key, RelayClient relay) {
            this.token=token; this.room=room; this.name=name; this.key=key; this.relay=relay;
        }
        void wipe() { Arrays.fill(key, (byte)0); }
    }
    static final class ChatLine {
        final String sender, body; final long time;
        ChatLine(String sender, String body, long time) { this.sender=sender; this.body=body; this.time=time; }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        history = new History(this); vault = new KeyVault(this);
        setup();
        worker.scheduleWithFixedDelay(this::poll, 2, 2, TimeUnit.SECONDS);
    }

    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private GradientDrawable bg(int color, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(1), stroke); return d;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return t;
    }
    private void space(LinearLayout layout, int height) { layout.addView(new View(this), new LinearLayout.LayoutParams(1,dp(height))); }
    private Button button(String value, boolean primary) {
        Button b = new Button(this); b.setText(value); b.setAllCaps(false); b.setTextColor(primary?WHITE:GREEN);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD); b.setBackground(bg(primary?GREEN:WHITE,12,primary?0:BORDER));
        b.setMinHeight(dp(46)); b.setPadding(dp(12),dp(8),dp(12),dp(8)); return b;
    }
    private EditText field(LinearLayout parent,String label,String hint,String value,int inputType) {
        parent.addView(text(label,13,INK,true)); space(parent,5);
        EditText e=new EditText(this); e.setHint(hint); e.setText(value); e.setTextSize(15);
        e.setTextColor(INK); e.setHintTextColor(MUTED); e.setSingleLine(true); e.setInputType(inputType);
        e.setBackground(bg(WHITE,12,BORDER)); e.setPadding(dp(12),dp(12),dp(12),dp(12));
        e.setSaveEnabled(false); parent.addView(e,new LinearLayout.LayoutParams(-1,dp(48))); space(parent,13); return e;
    }
    private void setRoot(LinearLayout container) {
        container.setBackgroundColor(P);
        container.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        container.setOnApplyWindowInsetsListener((v,insets) -> {
            int top=insets.getSystemWindowInsetTop(), bottom=insets.getSystemWindowInsetBottom();
            v.setPadding(dp(16)+insets.getSystemWindowInsetLeft(),dp(12)+top,
                    dp(16)+insets.getSystemWindowInsetRight(),dp(12)+bottom);
            return insets;
        });
        setContentView(container);
        container.requestApplyInsets();
    }

    private void setup() {
        root=column(); setRoot(root);
        ScrollView page = new ScrollView(this); page.setFillViewport(true); root.addView(page,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout inner=column(); page.addView(inner); 
        inner.addView(text("CIPHERROOM",13,GREEN,true)); space(inner,10);
        inner.addView(text("Private by design.",32,INK,true)); space(inner,6);
        inner.addView(text("Encrypted chat prototype",16,MUTED,false)); space(inner,22);
        LinearLayout panel=column(); panel.setPadding(dp(16),dp(16),dp(16),dp(16)); panel.setBackground(bg(WHITE,20,BORDER)); inner.addView(panel);
        panel.addView(text("Join a room",21,INK,true)); space(panel,14);
        server=field(panel,"Relay address","http://10.0.2.2:8765",previousServer,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        room=field(panel,"Room code","16–64 letters, digits, _ or -",previousRoom,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        Button generate=button("Generate new room code",false); panel.addView(generate);
        generate.setOnClickListener(v->room.setText(Crypto.randomRoom())); space(panel,12);
        nickname=field(panel,"Display name","e.g. Alice",previousNick,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        passphrase=field(panel,"Shared passphrase","At least 12 characters", "",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        remember=new CheckBox(this); remember.setText("Remember key on this device"); remember.setTextColor(INK); panel.addView(remember);
        panel.addView(text("Share your room code and a strong passphrase privately with the other participant.",12,MUTED,false)); space(panel,10);
        join=button("Unlock & connect",true); panel.addView(join); join.setOnClickListener(v->open(false)); space(panel,8);
        restore=button("Use remembered key",false); panel.addView(restore); restore.setOnClickListener(v->open(true)); space(panel,8);
        Button forget=button("Forget saved key",false); panel.addView(forget);
        forget.setOnClickListener(v->{String code=room.getText().toString().trim();
            if (!code.matches("[A-Za-z0-9_-]{16,64}")) { setStatus("Enter a valid room code."); return; }
            int token=generation;
            worker.execute(()->{vault.forget(code); post(token,()->setStatus("Remembered key removed."));});
        });
        space(panel,10); status=text("",13,MUTED,false); panel.addView(status);
        space(inner,15); inner.addView(text("AES-256-GCM  •  Local encrypted history",13,MUTED,true)); space(inner,5);
        inner.addView(text("For learning and local testing. HTTP is permitted only in debug builds.",12,MUTED,false));
    }

    private void setStatus(String value) { if (status!=null) status.setText(value); }
    private void post(int token, Runnable action) {
        runOnUiThread(()->{ if (!destroyed && generation==token) action.run(); });
    }
    private void open(boolean saved) {
        String address=server.getText().toString().trim(), code=room.getText().toString().trim(),
                 name=nickname.getText().toString().trim();
        if (!code.matches("[A-Za-z0-9_-]{16,64}") || name.isEmpty() || name.length()>32) {
            setStatus("Enter a valid room code and a display name of 1–32 characters."); return;
        }
        try {
            URI uri=URI.create(address);
            if (!("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) || uri.getHost()==null
                    || uri.getUserInfo()!=null || uri.getQuery()!=null || uri.getFragment()!=null
                    || !(uri.getPath().isEmpty() || "/".equals(uri.getPath())))
                throw new IllegalArgumentException();
        } catch (Exception e) { setStatus("Enter a valid HTTP or HTTPS relay address, with no path."); return; }
        if (!saved && passphrase.length()<12) { setStatus("Use a strong passphrase of at least 12 characters."); return; }
        char[] secret=new char[passphrase.length()];
        passphrase.getText().getChars(0,secret.length,secret,0); passphrase.setText("");
        boolean store=remember.isChecked(); int token=++generation;
        previousServer=address; previousRoom=code; previousNick=name;
        join.setEnabled(false); restore.setEnabled(false); setStatus("Unlocking room…");
        worker.execute(()->{
            byte[] key=null;
            try {
                key=saved?vault.load(code):Crypto.deriveKey(secret,code);
                if (!saved && store) vault.save(code,key);
                if (token!=generation || destroyed) return;
                if (active!=null) active.wipe();
                Session current=new Session(token,code,name,key,new RelayClient(address)); active=current; key=null;
                post(token,()->chat(current));
                showHistory(current, "Connecting…");
                poll();
            } catch (Exception e) {
                post(token,()->{setStatus(saved?"Could not unlock a remembered key. Re-enter the passphrase.":"Unable to unlock room. Check inputs and device key storage.");
                    join.setEnabled(true); restore.setEnabled(true);});
            } finally {
                Arrays.fill(secret,'\0'); if(key!=null) Arrays.fill(key,(byte)0);
            }
        });
    }

    private void chat(Session current) {
        root=column(); setRoot(root);
        LinearLayout header=new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout headText=column(); headText.addView(text("CipherRoom",25,INK,true));
        headText.addView(text("Room " + current.room.substring(0,8) + "…  •  " + current.name,12,MUTED,false));
        header.addView(headText,new LinearLayout.LayoutParams(0,-2,1));
        Button lock=button("Lock",false); header.addView(lock); lock.setOnClickListener(v->lock()); root.addView(header);
        space(root,10); status=text("Connecting…",13,GREEN,true); root.addView(status);
        space(root,10);
        scroll=new ScrollView(this); scroll.setFillViewport(true); messages=column(); messages.setPadding(dp(4),dp(4),dp(4),dp(4));
        scroll.addView(messages); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.BOTTOM);
        composer=new EditText(this); composer.setHint("Write a message…"); composer.setTextColor(INK); composer.setHintTextColor(MUTED);
        composer.setTextSize(16); composer.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        composer.setMaxLines(4); composer.setSaveEnabled(false); composer.setBackground(bg(WHITE,14,BORDER)); composer.setPadding(dp(12),dp(10),dp(12),dp(10));
        row.addView(composer,new LinearLayout.LayoutParams(0,-2,1)); send=button("Send",true);
        LinearLayout.LayoutParams margin=new LinearLayout.LayoutParams(-2,dp(48)); margin.leftMargin=dp(8); row.addView(send,margin);
        send.setOnClickListener(v->sendMessage(current)); root.addView(row); space(root,7);
        root.addView(text("Messages are encrypted before sending.",12,MUTED,false));
    }

    private void lock() {
        int token=++generation;
        if(composer!=null) composer.setText("");
        lastRender="";
        setup();
        worker.execute(()->{if(active!=null && active.token<token){active.wipe();active=null;}});
    }

    private void sendMessage(Session current) {
        String body=composer.getText().toString(); if(body.trim().isEmpty()) return;
        if(body.length()>2000) {setStatus("Message must be 2,000 characters or fewer.");return;}
        send.setEnabled(false);
        worker.execute(()->{
            if(active!=current || current.token!=generation) return;
            try {
                String id=UUID.randomUUID().toString();
                String payload=new JSONObject().put("sender",current.name).put("body",body)
                       .put("time",System.currentTimeMillis()).toString();
                Crypto.Box box=Crypto.encrypt(current.key,current.room,id,payload);
                Envelope accepted=current.relay.send(current.room,new Envelope(id,box.nonce,box.ciphertext,0));
                history.store(current.room,accepted);
                post(current.token,()->{if(composer.getText().toString().equals(body)) composer.setText("");send.setEnabled(true);});
                showHistory(current,"Connected • encrypted"); poll();
            } catch(Exception e) {post(current.token,()->{setStatus("Send failed — check the relay and try again. Delivery may be uncertain.");send.setEnabled(true);});}
        });
    }

    private void poll() {
        Session s=active;
        if(s==null || s.token!=generation || destroyed) return;
        try {
            List<Envelope> batch=s.relay.receive(s.room,s.cursor);
            for(Envelope e:batch) {
                // Authenticate and validate before accepting into local history.
                try { decode(s,e); history.store(s.room,e); }
                catch(Exception invalid) { s.rejected++; /* Never display invalid plaintext. */ }
                s.cursor=Math.max(s.cursor,e.sequence);
            }
            showHistory(s,"Connected • encrypted" + (batch.size()==100?" • syncing…":"")
                + (s.rejected>0?" • "+s.rejected+" failed authentication; check shared passphrase":""));
        } catch(Exception e) { showHistory(s,"Offline • showing local history; retrying…"); }
    }

    private ChatLine decode(Session s, Envelope e) throws Exception {
        JSONObject p=new JSONObject(Crypto.decrypt(s.key,s.room,e.id,new Crypto.Box(e.nonce,e.ciphertext)));
        String sender=p.getString("sender"), body=p.getString("body"); long time=p.getLong("time");
        if(sender.isEmpty() || sender.length()>32 || body.length()>2000 || time<=0) throw new IllegalArgumentException("Bad payload");
        return new ChatLine(sender,body,time);
    }
    private void showHistory(Session s, String state) {
        try {
            List<Envelope> encrypted=history.list(s.room);
            List<ChatLine> lines=new ArrayList<>(); int invalid=0;
            for(Envelope e:encrypted) {try{lines.add(decode(s,e));}catch(Exception e2){invalid++;}}
            String label=invalid>0?state+" • some stored messages could not be decrypted":state;
            post(s.token,()->render(s,lines,label));
        } catch(Exception e) { post(s.token,()->setStatus("Local history could not be loaded.")); }
    }
    private String lastRender="";
    private void render(Session s,List<ChatLine> lines,String label) {
        setStatus(label);
        // Preserve scroll position unless conversation content changes.
        StringBuilder signature=new StringBuilder().append(s.token);
        for(ChatLine line:lines) signature.append('|').append(line.time).append(':').append(line.sender.hashCode()).append(':').append(line.body.hashCode());
        String current=signature.toString(); if(current.equals(lastRender)) return; lastRender=current;
        messages.removeAllViews();
        if(lines.isEmpty()) {
            TextView empty=text("No messages yet. Start a conversation.",15,MUTED,false); empty.setGravity(Gravity.CENTER);
            messages.addView(empty,new LinearLayout.LayoutParams(-1,dp(150)));
        }
        for(ChatLine line:lines) {
            boolean mine=line.sender.equals(s.name);
            LinearLayout bubble=column(); bubble.setPadding(dp(13),dp(9),dp(13),dp(9));
            bubble.setBackground(bg(mine?GREEN:WHITE,16,mine?0:BORDER));
            bubble.addView(text(line.sender,12,mine?0xffd7eee7:GREEN,true)); space(bubble,4);
            TextView message=text(line.body,16,mine?WHITE:INK,false); message.setTextIsSelectable(true); bubble.addView(message); space(bubble,4);
            bubble.addView(text(timeFormat.format(new Date(line.time)),10,mine?0xffd7eee7:MUTED,false));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);
            p.gravity=mine?Gravity.END:Gravity.START; p.bottomMargin=dp(9); p.leftMargin=mine?dp(42):0;p.rightMargin=mine?0:dp(42);
            messages.addView(bubble,p);
        }
        scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }
    @Override public void onBackPressed() { if(composer!=null && root!=null && messages!=null && status!=null && join!=null && !join.isShown()) lock(); else super.onBackPressed(); }
    @Override protected void onDestroy() {
        destroyed=true; generation++;
        worker.execute(()->{if(active!=null)active.wipe();history.close();}); worker.shutdown(); super.onDestroy();
    }
}
