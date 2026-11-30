package com.fishbowl.mobile;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.database.FirebaseDatabase;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A standalone profile page. Own profile is editable; other users are read-only. */
public final class ProfileActivity extends Activity {
    public static final String EXTRA_UID = "com.fishbowl.mobile.PROFILE_UID";
    private static final long IDLE_AFTER_MS = 5L * 60L * 1000L;

    private String uid;
    private boolean ownProfile;
    private Ui ui;
    private Palette palette;
    private LinearLayout content;
    private LinearLayout editor;
    private Button editButton;
    private String joinedAtValue = "";
    private String profileName = "FishBowl User";
    private String photoUrl = "";
    private String bannerUrl = "";
    private String pronouns = "";
    private String about = "";
    private String status = "";
    private String location = "";
    private String website = "";
    private List<String> interests = new ArrayList<>();
    private List<String> hobbies = new ArrayList<>();
    private List<String> likes = new ArrayList<>();
    private List<String> badges = new ArrayList<>();
    private long joinedAt;
    private long lastPresenceWriteMs;

    private EditText nameField, photoField, bannerField, pronounsField, aboutField;
    private EditText interestsField, hobbiesField, likesField, locationField, websiteField, statusField;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(0, 91, 91));
        getWindow().setNavigationBarColor(Color.BLACK);
        uid = getIntent().getStringExtra(EXTRA_UID);
        FirebaseUser me = FirebaseAuth.getInstance().getCurrentUser();
        ownProfile = me != null && me.getUid().equals(uid);
        if (TextUtils.isEmpty(uid)) { finish(); return; }
        palette = Palette.byName("Classic");
        ui = new Ui(this, palette);
        buildShell();
        loadProfile();
    }

    @Override protected void onStart() {
        super.onStart();
        FirebaseUser me = FirebaseAuth.getInstance().getCurrentUser();
        if (me != null) {
            Map<String, Object> active = new HashMap<>();
            active.put("online", true);
            active.put("updatedAt", ServerValue.TIMESTAMP);
            FirebaseDatabase.getInstance().getReference("presence").child(me.getUid()).updateChildren(active);
            lastPresenceWriteMs = System.currentTimeMillis();
        }
    }

    @Override protected void onStop() {
        FirebaseUser me = FirebaseAuth.getInstance().getCurrentUser();
        if (me != null) {
            Map<String, Object> offline = new HashMap<>();
            offline.put("online", false);
            offline.put("updatedAt", ServerValue.TIMESTAMP);
            FirebaseDatabase.getInstance().getReference("presence").child(me.getUid()).updateChildren(offline);
        }
        super.onStop();
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (event != null && event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            long now = System.currentTimeMillis();
            if (now - lastPresenceWriteMs >= 60_000L) {
                lastPresenceWriteMs = now;
                FirebaseUser me = FirebaseAuth.getInstance().getCurrentUser();
                if (me != null) FirebaseDatabase.getInstance().getReference("presence").child(me.getUid())
                        .child("updatedAt").setValue(ServerValue.TIMESTAMP);
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(palette.desktop);
        root.setPadding(dp(10), dp(8), dp(10), dp(8));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Button back = ui.button("← Back", palette.soft, palette.text, 14f);
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(92), dp(44)));
        TextView title = ui.text(ownProfile ? "My FishBowl Profile" : "FishBowl Profile", 18f, palette.titleText, true, false);
        title.setGravity(Gravity.CENTER);
        top.addView(title, new LinearLayout.LayoutParams(0, dp(44), 1f));
        root.addView(top, matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(12), dp(12), dp(16));
        content.setBackground(ui.raised(palette.surface));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        scrollLp.topMargin = dp(8);
        root.addView(scroll, scrollLp);

        editor = new LinearLayout(this);
        editor.setOrientation(LinearLayout.VERTICAL);
        editor.setVisibility(View.GONE);

        if (ownProfile) {
            editButton = ui.button("Edit Profile", palette.accent, palette.titleText, 15f);
            LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(-1, dp(48));
            editLp.topMargin = dp(8);
            root.addView(editButton, editLp);
            editButton.setOnClickListener(v -> toggleEditor());
        }
        setContentView(root);
    }

    private void loadProfile() {
        FirebaseDatabase.getInstance().getReference("users").child(uid).get()
                .addOnSuccessListener(snapshot -> {
                    readProfile(snapshot);
                    renderProfile();
                    loadPresence();
                })
                .addOnFailureListener(error -> Toast.makeText(this, "Could not load profile: " + error.getMessage(), Toast.LENGTH_LONG).show());
    }

    private void readProfile(DataSnapshot s) {
        profileName = value(s.child("displayName"));
        if (TextUtils.isEmpty(profileName)) profileName = "FishBowl User";
        photoUrl = value(s.child("photoURL"));
        if (TextUtils.isEmpty(photoUrl)) photoUrl = value(s.child("photoUrl"));
        bannerUrl = value(s.child("bannerURL"));
        pronouns = value(s.child("pronouns"));
        about = value(s.child("about"));
        if (TextUtils.isEmpty(about)) about = value(s.child("bio"));
        status = value(s.child("status"));
        location = value(s.child("location"));
        website = value(s.child("website"));
        interests = listValue(s.child("interests"));
        hobbies = listValue(s.child("hobbies"));
        likes = listValue(s.child("likes"));
        badges = listValue(s.child("badges"));
        joinedAt = number(s.child("createdAt"));
        if (joinedAt <= 0) joinedAt = number(s.child("joinedAt"));
        joinedAtValue = joinedAt > 0
                ? new SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(new Date(joinedAt))
                : "Join date not available";
    }

    private void renderProfile() {
        content.removeAllViews();
        FrameLayout banner = new FrameLayout(this);
        banner.setBackground(new ColorDrawable(palette.soft));
        ImageView bannerImage = new ImageView(this);
        bannerImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        banner.addView(bannerImage, new FrameLayout.LayoutParams(-1, -1));
        TextView fallback = ui.text("FISHBOWL", 22f, palette.titleText, true, false);
        fallback.setGravity(Gravity.CENTER);
        banner.addView(fallback, new FrameLayout.LayoutParams(-1, -1));
        content.addView(banner, new LinearLayout.LayoutParams(-1, dp(156)));
        if (!TextUtils.isEmpty(bannerUrl)) {
            Glide.with(this).load(bannerUrl).diskCacheStrategy(DiskCacheStrategy.ALL).centerCrop().into(bannerImage);
            fallback.setVisibility(View.GONE);
        }

        LinearLayout hero = new LinearLayout(this);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(0, dp(12), 0, dp(12));
        ImageView avatar = new ImageView(this);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setImageResource(android.R.drawable.sym_def_app_icon);
        LinearLayout.LayoutParams avatarLp = new LinearLayout.LayoutParams(dp(88), dp(88));
        avatarLp.rightMargin = dp(12);
        hero.addView(avatar, avatarLp);
        if (!TextUtils.isEmpty(photoUrl)) Glide.with(this).load(photoUrl).circleCrop().diskCacheStrategy(DiskCacheStrategy.ALL).into(avatar);
        LinearLayout identity = new LinearLayout(this);
        identity.setOrientation(LinearLayout.VERTICAL);
        identity.addView(ui.text(profileName, 22f, palette.titleText, true, false), matchWrap());
        TextView presenceText = ui.body("Checking status…");
        presenceText.setTag("presence");
        identity.addView(presenceText, matchWrap());
        if (!TextUtils.isEmpty(pronouns)) identity.addView(ui.text(pronouns, 13f, palette.link, false, false), matchWrap());
        if (!TextUtils.isEmpty(status)) identity.addView(ui.body(status), matchWrap());
        hero.addView(identity, new LinearLayout.LayoutParams(0, -2, 1f));
        content.addView(hero, matchWrap());

        section("About me", about);
        section("Interests", join(interests));
        section("Hobbies", join(hobbies));
        section("Likes & favorites", join(likes));
        section("Location", location);
        section("Website", website);
        section("Badges", join(badges));
        section("Joined FishBowl", joinedAtValue);
        content.addView(editor, matchWrap());
        buildEditor();
    }

    private void loadPresence() {
        FirebaseDatabase.getInstance().getReference("presence").child(uid).get()
                .addOnSuccessListener(s -> {
                    boolean online = Boolean.TRUE.equals(s.child("online").getValue());
                    long updated = number(s.child("updatedAt"));
                    String state = !online ? "Offline" : (updated > 0 && System.currentTimeMillis() - updated > IDLE_AFTER_MS ? "Idle" : "Online");
                    TextView label = content.findViewWithTag("presence");
                    if (label != null) {
                        label.setText("● " + state);
                        label.setTextColor("Online".equals(state) ? Color.rgb(35, 160, 85) : ("Idle".equals(state) ? 0xFFFFA000 : palette.muted));
                    }
                });
    }

    private void buildEditor() {
        editor.removeAllViews();
        editor.addView(ui.heading("Edit your profile"), matchWrap());
        nameField = field("Display name", profileName, false);
        photoField = field("Profile picture URL", photoUrl, false);
        bannerField = field("Banner image or GIF URL", bannerUrl, false);
        pronounsField = field("Pronouns", pronouns, false);
        aboutField = field("About me", about, true);
        interestsField = field("Interests (comma separated)", join(interests), true);
        hobbiesField = field("Hobbies (comma separated)", join(hobbies), true);
        likesField = field("Likes & favorites (comma separated)", join(likes), true);
        locationField = field("Location", location, false);
        websiteField = field("Website URL", website, false);
        statusField = field("Status message", status, false);
        Button save = ui.button("Save Profile", palette.accent, palette.titleText, 14f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(46));
        lp.topMargin = dp(10);
        editor.addView(save, lp);
        save.setOnClickListener(v -> saveProfile());
        Button cancel = ui.button("Cancel", palette.soft, palette.text, 14f);
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(-1, dp(42));
        cancelLp.topMargin = dp(5);
        editor.addView(cancel, cancelLp);
        cancel.setOnClickListener(v -> { editor.setVisibility(View.GONE); editButton.setText("Edit Profile"); });
    }

    private void toggleEditor() {
        if (editor.getVisibility() == View.VISIBLE) {
            saveProfile();
        } else {
            editor.setVisibility(View.VISIBLE);
            editButton.setText("Save Profile");
        }
    }

    private void saveProfile() {
        if (!ownProfile) return;
        String newName = text(nameField).trim();
        if (newName.length() < 2 || newName.length() > 32) {
            Toast.makeText(this, "Display name must be 2 to 32 characters.", Toast.LENGTH_SHORT).show();
            return;
        }
        Map<String, Object> updates = new HashMap<>();
        updates.put("displayName", newName);
        updates.put("photoURL", text(photoField).trim());
        updates.put("bannerURL", text(bannerField).trim());
        updates.put("pronouns", text(pronounsField).trim());
        updates.put("about", text(aboutField).trim());
        updates.put("interests", split(text(interestsField)));
        updates.put("hobbies", split(text(hobbiesField)));
        updates.put("likes", split(text(likesField)));
        updates.put("location", text(locationField).trim());
        updates.put("website", text(websiteField).trim());
        updates.put("status", text(statusField).trim());
        if (joinedAt <= 0) updates.put("createdAt", ServerValue.TIMESTAMP);
        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users").child(uid);
        ref.updateChildren(updates).addOnSuccessListener(v -> {
            Toast.makeText(this, "Profile saved.", Toast.LENGTH_SHORT).show();
            loadProfile();
            editor.setVisibility(View.GONE);
            editButton.setText("Edit Profile");
        }).addOnFailureListener(e -> Toast.makeText(this, "Could not save profile: " + e.getMessage(), Toast.LENGTH_LONG).show());
    }

    private EditText field(String label, String value, boolean multiline) {
        TextView caption = ui.caption(label);
        editor.addView(caption, matchWrap());
        EditText input = ui.input(label, android.text.InputType.TYPE_CLASS_TEXT | (multiline ? android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        input.setText(value == null ? "" : value);
        if (multiline) { input.setMinLines(2); input.setGravity(Gravity.TOP | Gravity.START); }
        editor.addView(input, new LinearLayout.LayoutParams(-1, multiline ? dp(78) : dp(46)));
        return input;
    }

    private void section(String heading, String value) {
        if (TextUtils.isEmpty(value)) return;
        TextView title = ui.heading(heading);
        title.setPadding(0, dp(12), 0, dp(3));
        content.addView(title, matchWrap());
        TextView body = ui.body(value);
        body.setPadding(dp(4), dp(3), dp(4), dp(5));
        content.addView(body, matchWrap());
    }

    private List<String> listValue(DataSnapshot snap) {
        ArrayList<String> out = new ArrayList<>();
        Object raw = snap.getValue();
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) if (item != null && !String.valueOf(item).trim().isEmpty()) out.add(String.valueOf(item).trim());
        } else if (raw instanceof Map) {
            for (Object item : ((Map<?, ?>) raw).values()) if (item != null && !String.valueOf(item).trim().isEmpty()) out.add(String.valueOf(item).trim());
        } else if (raw != null) out.addAll(split(String.valueOf(raw)));
        return out;
    }

    private List<String> split(String raw) {
        ArrayList<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String part : raw.split("[,\\n]")) if (!part.trim().isEmpty()) out.add(part.trim());
        return out;
    }

    private String join(List<String> values) { return values == null ? "" : TextUtils.join(" · ", values); }
    private String value(DataSnapshot s) { Object v = s.getValue(); return v == null ? "" : String.valueOf(v); }
    private long number(DataSnapshot s) { Object v = s.getValue(); return v instanceof Number ? ((Number) v).longValue() : 0L; }
    private String text(EditText field) { return field == null ? "" : field.getText().toString(); }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(-1, -2); }
}
