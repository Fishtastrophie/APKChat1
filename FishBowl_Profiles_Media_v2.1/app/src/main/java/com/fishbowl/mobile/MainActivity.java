package com.fishbowl.mobile;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.ChildEventListener;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * FishBowl Public Chat for Android (v1.6).
 *
 * Same Firebase project and data layout as v1.5:
 *   users/{uid}                      displayName, status, color, theme
 *   presence/{uid}                   online, room, updatedAt
 *   friends/{uid}/{otherUid}         true | false
 *   blocks/{uid}/{otherUid}          true | false
 *   rooms/{roomId}/messages/{push}   uid, displayName, text, createdAt
 *
 * The UI is built in code (no XML layouts), styled after the desktop client.
 */
public class MainActivity extends Activity implements SwipeFrameLayout.Listener {

    // ---- fixed data -----------------------------------------------------------------

    private static final String[] ROOM_IDS = {"room1", "art", "movies", "music", "games", "general"};
    private static final String[] ROOM_NAMES = {"Public Chat", "Art", "Movies", "Music", "Gaming", "General"};
    private static final String[] COLOR_VALUES = {
            "#0000ff", "#000000", "#ff0000", "#ff8800", "#c18a18", "#16802a", "#800080", "#e14a8e"};
    private static final String[] COLOR_NAMES = {
            "Blue", "Black", "Red", "Orange", "Yellow", "Green", "Purple", "Pink"};

    private static final int MESSAGE_LIMIT = 100;
    private static final int MAX_MESSAGE_LENGTH = 500;
    private static final long MESSAGE_TTL_MS = 12L * 60L * 60L * 1000L;
    private static final String DEFAULT_COLOR = "#0000ff";
    private static final String DEFAULT_THEME = "Classic";
    private static final String RULES_MESSAGE =
            "Your organizer needs to publish the updated Firebase rules to enable profiles, rooms and online lists.";

    private static final int ACCOUNT_DESKTOP = 0xFF008080; // teal desktop behind the account window

    private static boolean persistenceConfigured;

    // ---- firebase -------------------------------------------------------------------

    private FirebaseAuth auth;
    private FirebaseDatabase database;

    private DatabaseReference messagesRef;
    private Query messagesQuery;
    private ChildEventListener messageListener;

    private DatabaseReference usersRef;
    private DatabaseReference presenceRootRef;
    private DatabaseReference friendsRef;
    private DatabaseReference blocksRef;
    private DatabaseReference connectedRef;
    private DatabaseReference myPresenceRef;
    private ValueEventListener usersListener;
    private ValueEventListener presenceListener;
    private ValueEventListener friendsListener;
    private ValueEventListener blocksListener;
    private ValueEventListener connectedListener;

    // ---- session state --------------------------------------------------------------

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());

    private final ArrayList<ChatMessage> messages = new ArrayList<>();
    private final Map<String, UserProfile> userProfiles = new HashMap<>();
    private final Map<String, Presence> presence = new HashMap<>();
    private final Set<String> friendIds = new HashSet<>();
    private final Set<String> blockedIds = new HashSet<>();

    private String activeRoom = "room1";
    private String displayName = "";
    private String activeTheme = DEFAULT_THEME;
    private String usernameColor = DEFAULT_COLOR;
    private String customStatus = "";
    private boolean creatingAccount;
    private boolean chatVisible;
    private boolean connected;
    private boolean drawerOpen;
    private boolean openingProfilePage;

    private String pendingColor = DEFAULT_COLOR;
    private String pendingTheme = DEFAULT_THEME;

    // ---- views ----------------------------------------------------------------------

    private Palette palette;
    private Ui ui;

    private EditText nameField;
    private EditText emailField;
    private EditText passwordField;
    private Button authButton;

    private SwipeFrameLayout swipeFrame;
    private View drawerScrim;
    private LinearLayout drawerPanel;
    private LinearLayout drawerRooms;
    private LinearLayout drawerFriends;
    private LinearLayout drawerOnline;
    private TextView onlineBadge;
    private TextView friendsBadge;
    private LinearLayout customizeBody;
    private TextView statusView;
    private TextView accountStatus;
    private EditText profileNameField;
    private EditText profileStatusField;
    private Button themeButton;
    private final List<TextView> colorSwatches = new ArrayList<>();

    private TextView roomLabelView;
    private ScrollView scroll;
    private LinearLayout messageList;
    private TextView welcomeView;
    private EditText composer;
    private static final int PICK_CHAT_IMAGE = 4107;
    private FirebaseStorage storage;
    private long lastActivityPresenceWriteMs;

    // ====================================================================================
    // Lifecycle
    // ====================================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        palette = Palette.byName(DEFAULT_THEME);
        ui = new Ui(this, palette);
        applyWindowColors();

        if (!initializeFirebase()) {
            showSetupRequired();
            return;
        }
        try {
            storage = FirebaseStorage.getInstance(FirebaseApp.getInstance());
        } catch (Exception ignored) { storage = null; }
        if (auth.getCurrentUser() == null) {
            showAuth(false);
        } else {
            loadProfileAndOpenChat();
        }
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (event != null && event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && chatVisible) {
            markPresenceActive();
        }
        return super.dispatchTouchEvent(event);
    }

    private void markPresenceActive() {
        if (!chatVisible || myPresenceRef == null) return;
        long now = System.currentTimeMillis();
        // Throttle writes: a single activity heartbeat at most once per minute.
        if (now - lastActivityPresenceWriteMs < 60_000L) return;
        lastActivityPresenceWriteMs = now;
        Map<String, Object> update = new HashMap<>();
        update.put("online", true);
        update.put("room", activeRoom);
        update.put("updatedAt", ServerValue.TIMESTAMP);
        myPresenceRef.updateChildren(update);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (chatVisible) {
            setPresence(true);
            openingProfilePage = false;
            if (purgeExpired()) renderMessages();
        }
    }

    @Override
    protected void onStop() {
        if (chatVisible && !openingProfilePage) setPresence(false);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        removeMessageListener();
        detachDirectoryListeners();
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (drawerPanel != null && ui != null) {
            drawerPanel.getLayoutParams().width = drawerWidthPx();
            drawerPanel.requestLayout();
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (drawerOpen) {
            setDrawerOpen(false);
            return;
        }
        super.onBackPressed();
    }

    // ---- SwipeFrameLayout.Listener ----

    @Override
    public boolean isDrawerOpen() {
        return drawerOpen;
    }

    @Override
    public void onSwipeOpenDrawer() {
        setDrawerOpen(true);
    }

    @Override
    public void onSwipeCloseDrawer() {
        setDrawerOpen(false);
    }

    // ====================================================================================
    // Firebase setup
    // ====================================================================================

    private boolean initializeFirebase() {
        String apiKey = BuildConfig.FIREBASE_API_KEY;
        String appId = BuildConfig.FIREBASE_APP_ID;
        String projectId = BuildConfig.FIREBASE_PROJECT_ID;
        String databaseUrl = BuildConfig.FIREBASE_DATABASE_URL;
        if (TextUtils.isEmpty(apiKey) || TextUtils.isEmpty(appId)
                || TextUtils.isEmpty(projectId) || TextUtils.isEmpty(databaseUrl)) {
            return false;
        }
        try {
            FirebaseApp app;
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseOptions options = new FirebaseOptions.Builder()
                        .setApiKey(apiKey)
                        .setApplicationId(appId)
                        .setProjectId(projectId)
                        .setDatabaseUrl(databaseUrl)
                        .setStorageBucket(BuildConfig.FIREBASE_STORAGE_BUCKET)
                        .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                        .build();
                app = FirebaseApp.initializeApp(this, options);
            } else {
                app = FirebaseApp.getInstance();
            }
            auth = FirebaseAuth.getInstance(app);
            database = FirebaseDatabase.getInstance(app);
            if (!persistenceConfigured) {
                persistenceConfigured = true;
                try {
                    database.setPersistenceEnabled(true);
                } catch (Exception ignored) {
                    // Already configured earlier in this process.
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ====================================================================================
    // Screens: setup / loading / auth
    // ====================================================================================

    private LinearLayout basePage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(palette.panel);
        return page;
    }

    private void forgetChatViews() {
        swipeFrame = null;
        drawerScrim = null;
        drawerPanel = null;
        drawerRooms = null;
        drawerFriends = null;
        drawerOnline = null;
        onlineBadge = null;
        friendsBadge = null;
        customizeBody = null;
        statusView = null;
        profileNameField = null;
        profileStatusField = null;
        themeButton = null;
        colorSwatches.clear();
        roomLabelView = null;
        scroll = null;
        messageList = null;
        welcomeView = null;
        composer = null;
        drawerOpen = false;
    }

    private void showSetupRequired() {
        chatVisible = false;
        forgetChatViews();
        TextView note = ui.body("This copy needs its FishBowl connection settings before it can join the chat. "
                + "Please contact the person who sent you the app.");
        setContentView(accountWindow("FishBowl", note, "Setup needed"));
    }


    private void showLoading(String message) {
        chatVisible = false;
        forgetChatViews();
        TextView note = ui.body(message);
        note.setGravity(Gravity.CENTER);
        note.setPadding(ui.dp(8), ui.dp(24), ui.dp(8), ui.dp(24));
        setContentView(accountWindow("FishBowl", note, "Working\u2026"));
    }

    /**
     * The desktop account manager: a framed window on a teal desktop with a gradient title bar,
     * caption buttons and a status bar. Used for sign in, register and loading screens.
     */
    private LinearLayout accountWindow(String title, View content, String status) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ACCOUNT_DESKTOP);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(false);
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setPadding(ui.dp(10), ui.dp(16), ui.dp(10), ui.dp(16));
        sv.addView(holder, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout window = new LinearLayout(this);
        window.setOrientation(LinearLayout.VERTICAL);
        window.setBackground(ui.raised(palette.panel, 3));
        window.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
        holder.addView(window, matchWrap());

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(ui.gradient());
        bar.setPadding(ui.dp(6), ui.dp(4), ui.dp(4), ui.dp(4));
        bar.setMinimumHeight(ui.dp(36));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.headphone_fish);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        bar.addView(icon, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
        TextView t = ui.text(title, 15f, palette.titleText, true, false);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tl.leftMargin = ui.dp(8);
        bar.addView(t, tl);
        Button min = ui.winButton("_");
        min.setOnClickListener(v -> moveTaskToBack(true));
        Button max = ui.winButton("\u25a1");
        Button close = ui.winButton("\u00d7");
        close.setOnClickListener(v -> finish());
        for (Button b : new Button[]{min, max, close}) {
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ui.dp(28), ui.dp(26));
            bl.leftMargin = ui.dp(2);
            bar.addView(b, bl);
        }
        window.addView(bar, matchWrap());

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(10));
        body.addView(content, matchWrap());
        window.addView(body, matchWrap());

        LinearLayout statusBar = new LinearLayout(this);
        statusBar.setOrientation(LinearLayout.HORIZONTAL);
        statusBar.setBackground(ui.sunken(palette.panel));
        statusBar.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        TextView left = ui.text("FishBowl Account Manager", 11f, palette.text, false, false);
        statusBar.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        accountStatus = ui.text(status, 11f, palette.text, false, false);
        statusBar.addView(accountStatus, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams sl = matchWrap();
        sl.setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        window.addView(statusBar, sl);

        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        return root;
    }


    private void showAuth(boolean keepInput) {
        chatVisible = false;
        String keepName = keepInput ? textOf(nameField) : "";
        String keepEmail = keepInput ? textOf(emailField) : "";
        String keepPassword = keepInput ? textOf(passwordField) : "";

        forgetChatViews();
        ui = new Ui(this, palette);
        applyWindowColors();

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        content.addView(ui.body("Welcome to FishBowl. Sign in to your account or create a new one below."),
                matchWrap());

        // Tabs: Sign in | Register
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams t1 = new LinearLayout.LayoutParams(0, ui.dp(42), 1f);
        LinearLayout.LayoutParams t2 = new LinearLayout.LayoutParams(0, ui.dp(42), 1f);
        t2.leftMargin = ui.dp(4);
        tabs.addView(authTab("Sign in", !creatingAccount, false), t1);
        tabs.addView(authTab("Register", creatingAccount, true), t2);
        LinearLayout.LayoutParams tabsLp = matchWrap();
        tabsLp.topMargin = ui.dp(14);
        content.addView(tabs, tabsLp);
        content.addView(ui.line());

        nameField = ui.input("Display name", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nameField.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        nameField.setText(keepName);
        final TextView nameCaption = ui.caption("Display name");
        content.addView(nameCaption, matchWrap());
        content.addView(nameField, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(46)));
        nameField.setVisibility(creatingAccount ? View.VISIBLE : View.GONE);
        nameCaption.setVisibility(creatingAccount ? View.VISIBLE : View.GONE);

        content.addView(ui.caption("Email address"), matchWrap());
        emailField = ui.input("Email address",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        emailField.setText(keepEmail);
        content.addView(emailField, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(46)));

        content.addView(ui.caption("Password"), matchWrap());
        passwordField = ui.input("6 characters or more",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        passwordField.setText(keepPassword);
        passwordField.setOnEditorActionListener((v, actionId, event) -> {
            submitAuth();
            return true;
        });
        content.addView(passwordField, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(46)));

        authButton = ui.button(creatingAccount ? "Create account" : "Sign in", palette.soft, palette.text, 16f);
        authButton.setOnClickListener(v -> submitAuth());
        LinearLayout.LayoutParams authLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(50));
        authLp.topMargin = ui.dp(18);
        content.addView(authButton, authLp);

        TextView note = ui.text("Your email is your sign-in name. Your chat display name can be changed "
                + "any time from the menu once you are signed in.", 11f,
                Palette.blend(palette.text, palette.panel, 0.35f), false, false);
        LinearLayout.LayoutParams noteLp = matchWrap();
        noteLp.topMargin = ui.dp(16);
        content.addView(note, noteLp);

        setContentView(accountWindow("FishBowl Account", content, "Ready"));
    }

    private TextView authTab(String label, final boolean active, final boolean registerTab) {
        TextView t = ui.text(label, 15f, palette.text, active, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(ui.raised(active ? palette.surface : palette.soft));
        t.setClickable(true);
        t.setOnClickListener(v -> {
            if (!active) {
                creatingAccount = registerTab;
                showAuth(true);
            }
        });
        return t;
    }


    private void setAuthBusy(boolean busy) {
        if (authButton != null) {
            authButton.setEnabled(!busy);
            authButton.setAlpha(busy ? 0.6f : 1f);
        }
        if (accountStatus != null) accountStatus.setText(busy ? "Please wait\u2026" : "Ready");
    }


    private void submitAuth() {
        final String email = textOf(emailField).trim();
        final String password = textOf(passwordField);
        final String name = creatingAccount ? textOf(nameField).trim() : "";

        if (creatingAccount && (name.length() < 2 || name.length() > 24)) {
            toast("Choose a display name with 2 to 24 characters.");
            return;
        }
        if (TextUtils.isEmpty(email) || password.length() < 6) {
            toast("Enter your email and a password with at least 6 characters.");
            return;
        }
        hideKeyboard();
        setAuthBusy(true);

        if (creatingAccount) {
            auth.createUserWithEmailAndPassword(email, password)
                    .addOnSuccessListener(result -> {
                        displayName = name;
                        FirebaseUser user = result.getUser();
                        if (user == null) {
                            setAuthBusy(false);
                            toast("Sign-in failed. Check the Firebase Authentication setup and try again.");
                            return;
                        }
                        Map<String, Object> profile = new HashMap<>();
                        profile.put("displayName", name);
                        profile.put("status", "");
                        profile.put("color", usernameColor);
                        profile.put("theme", activeTheme);
                        profile.put("createdAt", ServerValue.TIMESTAMP);
                        database.getReference("users").child(user.getUid()).updateChildren(profile)
                                .addOnSuccessListener(v -> showChat())
                                .addOnFailureListener(e -> {
                                    showChat();
                                    toast(RULES_MESSAGE);
                                });
                    })
                    .addOnFailureListener(e -> {
                        setAuthBusy(false);
                        toast(authFailureMessage(e));
                    });
        } else {
            auth.signInWithEmailAndPassword(email, password)
                    .addOnSuccessListener(result -> loadProfileAndOpenChat())
                    .addOnFailureListener(e -> {
                        setAuthBusy(false);
                        toast(authFailureMessage(e));
                    });
        }
    }

    private void loadProfileAndOpenChat() {
        final FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            showAuth(false);
            return;
        }
        showLoading("Signing you in\u2026");
        database.getReference("users").child(user.getUid()).get()
                .addOnSuccessListener(snap -> {
                    String name = asString(snap.child("displayName").getValue());
                    String color = asString(snap.child("color").getValue());
                    String theme = asString(snap.child("theme").getValue());
                    String status = asString(snap.child("status").getValue());

                    usernameColor = TextUtils.isEmpty(color) ? DEFAULT_COLOR : color;
                    activeTheme = Palette.exists(theme) ? Palette.byName(theme).name : DEFAULT_THEME;
                    customStatus = status;
                    palette = Palette.byName(activeTheme);

                    boolean needsWrite = false;
                    if (TextUtils.isEmpty(name)) {
                        String email = user.getEmail();
                        name = "Tester";
                        if (email != null && email.indexOf('@') > 0) {
                            name = email.substring(0, email.indexOf('@'));
                        }
                        if (name.length() > 24) name = name.substring(0, 24);
                        needsWrite = true;
                    }
                    displayName = name;

                    if (needsWrite) {
                        Map<String, Object> profile = new HashMap<>();
                        profile.put("displayName", displayName);
                        profile.put("status", customStatus);
                        profile.put("color", usernameColor);
                        profile.put("theme", activeTheme);
                        database.getReference("users").child(user.getUid()).updateChildren(profile)
                                .addOnSuccessListener(v -> showChat())
                                .addOnFailureListener(e -> {
                                    showChat();
                                    toast(RULES_MESSAGE);
                                });
                    } else {
                        showChat();
                    }
                })
                .addOnFailureListener(e -> {
                    String msg = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
                    if (msg.contains("permission")) {
                        auth.signOut();
                    }
                    creatingAccount = false;
                    showAuth(false);
                    toast(databaseFailureMessage(e));
                });
    }

    // ====================================================================================
    // Screen: chat
    // ====================================================================================

    private void showChat() {
        removeMessageListener();
        detachDirectoryListeners();
        messages.clear();
        forgetChatViews();
        chatVisible = true;

        ui = new Ui(this, palette);
        applyWindowColors();

        // Desktop-style framed window on the desktop colour.
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(palette.desktop);
        shell.setPadding(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(5));

        LinearLayout window = new LinearLayout(this);
        window.setOrientation(LinearLayout.VERTICAL);
        window.setBackground(ui.raised(palette.panel, 3));
        window.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
        shell.addView(window, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));

        // ---- title bar: name left, small outlined buttons right ----
        LinearLayout bar = ui.titleBar("FishBowl Public Chat", false);
        Button menu = ui.headerButton("\u2630  Menu");
        menu.setOnClickListener(v -> setDrawerOpen(true));
        bar.addView(menu, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, ui.dp(36)));
        Button signOut = ui.headerButton("Sign out");
        signOut.setOnClickListener(v -> confirmSignOut());
        LinearLayout.LayoutParams outLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, ui.dp(36));
        outLp.leftMargin = ui.dp(6);
        bar.addView(signOut, outLp);
        window.addView(bar, matchWrap());

        // ---- notice bar: yellow note + connection status ----
        LinearLayout notice = new LinearLayout(this);
        notice.setOrientation(LinearLayout.HORIZONTAL);
        notice.setGravity(Gravity.CENTER_VERTICAL);
        notice.setBackgroundColor(palette.soft);
        notice.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));

        SpannableStringBuilder note = new SpannableStringBuilder("To ALL Chatters: Messages disappear after 12 hours!");
        note.setSpan(new StyleSpan(Typeface.BOLD), 0, 16, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int hrs = note.toString().indexOf("12 hours!");
        note.setSpan(new StyleSpan(Typeface.BOLD), hrs, note.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView noteView = ui.text("", 11f, 0xFF4A3B00, false, false);
        noteView.setText(note);
        noteView.setBackground(ui.outlined(0xFFFFF3C4, 0xFFD8B75D, 2));
        noteView.setPadding(ui.dp(8), ui.dp(5), ui.dp(8), ui.dp(5));
        notice.addView(noteView, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        statusView = ui.text("", 12f, palette.text, true, false);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stLp.leftMargin = ui.dp(10);
        notice.addView(statusView, stLp);
        window.addView(notice, matchWrap());
        window.addView(ui.line());

        // ---- "Message History" card ----
        LinearLayout area = new LinearLayout(this);
        area.setOrientation(LinearLayout.VERTICAL);
        area.setPadding(ui.dp(7), ui.dp(7), ui.dp(7), ui.dp(5));

        LinearLayout card = ui.card();
        card.setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2));

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setBackground(ui.gradient());
        heading.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4));
        heading.setMinimumHeight(ui.dp(34));
        TextView hTitle = ui.text("Message History", 13f, palette.titleText, true, false);
        heading.addView(hTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        roomLabelView = ui.text("", 11f, palette.titleText, false, false);
        heading.addView(roomLabelView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(heading, matchWrap());

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackground(ui.sunken(palette.surface));
        scroll.setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2));
        messageList = new LinearLayout(this);
        messageList.setOrientation(LinearLayout.VERTICAL);
        messageList.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6));
        scroll.addView(messageList, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        // When the keyboard opens the list shrinks; keep the newest message in view.
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((b - t) < (ob - ot)) scrollToBottom();
        });
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.setMargins(ui.dp(4), ui.dp(5), ui.dp(4), ui.dp(4));
        card.addView(scroll, scrollLp);

        area.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        window.addView(area, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- composer: "Message" label, big field, Send Msg ----
        window.addView(ui.line());
        LinearLayout composerArea = new LinearLayout(this);
        composerArea.setOrientation(LinearLayout.VERTICAL);
        composerArea.setPadding(ui.dp(9), ui.dp(8), ui.dp(9), ui.dp(2));
        composerArea.addView(ui.text("Message", 12f, palette.text, true, false), matchWrap());

        LinearLayout composerRow = new LinearLayout(this);
        composerRow.setOrientation(LinearLayout.HORIZONTAL);
        composerRow.setGravity(Gravity.CENTER_VERTICAL);
        composer = ui.input("Type a message\u2026",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        composer.setImeOptions(EditorInfo.IME_ACTION_SEND);
        composer.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_MESSAGE_LENGTH)});
        composer.setOnEditorActionListener((v, actionId, event) -> {
            sendMessage();
            return true;
        });
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, ui.dp(50), 1f);
        cl.topMargin = ui.dp(4);
        composerRow.addView(composer, cl);

        Button attach = ui.button("+", palette.soft, palette.text, 22f);
        LinearLayout.LayoutParams attachLp = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(50));
        attachLp.leftMargin = ui.dp(6);
        attachLp.topMargin = ui.dp(4);
        composerRow.addView(attach, attachLp);
        attach.setOnClickListener(v -> chooseChatImage());

        Button send = ui.button("Send Msg", palette.soft, palette.text, 14f);
        send.setOnClickListener(v -> sendMessage());
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(ui.dp(88), ui.dp(50));
        sendLp.leftMargin = ui.dp(8);
        sendLp.topMargin = ui.dp(4);
        composerRow.addView(send, sendLp);
        composerArea.addView(composerRow, matchWrap());

        TextView tagline = ui.text("Losers Unite, We Chud Together", 11f,
                Palette.blend(palette.text, palette.panel, 0.35f), false, false);
        tagline.setPadding(ui.dp(2), ui.dp(8), ui.dp(2), ui.dp(6));
        composerArea.addView(tagline, matchWrap());
        window.addView(composerArea, matchWrap());

        // ---- swipe root with drawer + scrim ----
        swipeFrame = new SwipeFrameLayout(this, this);
        swipeFrame.setBackgroundColor(palette.desktop);
        swipeFrame.addView(shell, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        drawerScrim = new View(this);
        drawerScrim.setBackgroundColor(0x66000000);
        drawerScrim.setVisibility(View.GONE);
        drawerScrim.setOnClickListener(v -> setDrawerOpen(false));
        swipeFrame.addView(drawerScrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        drawerPanel = buildDrawer();
        drawerPanel.setVisibility(View.GONE);
        swipeFrame.addView(drawerPanel, new FrameLayout.LayoutParams(
                drawerWidthPx(), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START));

        setContentView(swipeFrame);

        updateRoomLabel();
        renderMessages();
        refreshDrawerLists();
        attachDirectoryListeners();
        attachMessageListener();
        setPresence(true);
    }


    private int drawerWidthPx() {
        int screen = getResources().getDisplayMetrics().widthPixels;
        return Math.min(ui.dp(330), screen - ui.dp(44));
    }

    private void confirmSignOut() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(ui.body("Sign out of FishBowl on this device?"), matchWrap());
        final Dialog dialog = windowDialog("Sign out", body);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button cancel = ui.button("Cancel");
        cancel.setOnClickListener(v -> dialog.dismiss());
        Button ok = ui.button("Sign out", palette.accent, palette.titleText, 14f);
        ok.setOnClickListener(v -> {
            dialog.dismiss();
            signOut();
        });
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, ui.dp(44), 1f);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, ui.dp(44), 1f);
        b.leftMargin = ui.dp(8);
        buttons.addView(cancel, a);
        buttons.addView(ok, b);
        LinearLayout.LayoutParams bl = matchWrap();
        bl.topMargin = ui.dp(14);
        body.addView(buttons, bl);
        showDialog(dialog);
    }

    private void signOut() {
        setDrawerOpen(false);
        removeMessageListener();
        detachDirectoryListeners();
        chatVisible = false;

        final FirebaseUser user = auth.getCurrentUser();
        final boolean[] finished = {false};
        final Runnable finish = () -> {
            if (finished[0]) return;
            finished[0] = true;
            auth.signOut();
            resetSession();
            showAuth(false);
        };
        if (user == null) {
            finish.run();
            return;
        }
        DatabaseReference ref = database.getReference("presence").child(user.getUid());
        ref.onDisconnect().cancel();
        Map<String, Object> off = new HashMap<>();
        off.put("online", Boolean.FALSE);
        off.put("room", activeRoom);
        off.put("updatedAt", ServerValue.TIMESTAMP);
        ref.setValue(off).addOnCompleteListener(task -> finish.run());
        mainHandler.postDelayed(finish, 1500);
    }

    private void resetSession() {
        messages.clear();
        userProfiles.clear();
        presence.clear();
        friendIds.clear();
        blockedIds.clear();
        activeRoom = "room1";
        displayName = "";
        customStatus = "";
        usernameColor = DEFAULT_COLOR;
        activeTheme = DEFAULT_THEME;
        palette = Palette.byName(DEFAULT_THEME);
        creatingAccount = false;
        nameField = null;
        emailField = null;
        passwordField = null;
        authButton = null;
    }

    // ====================================================================================
    // Menu drawer
    // ====================================================================================

    private LinearLayout buildDrawer() {
        pendingColor = usernameColor;
        pendingTheme = activeTheme;

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(ui.raised(palette.panel, 3));
        panel.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
        panel.setElevation(ui.dp(10));
        panel.setClickable(true); // swallow touches so they don't reach the chat underneath

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackground(ui.gradient());
        head.setPadding(ui.dp(12), ui.dp(6), ui.dp(6), ui.dp(6));
        head.setMinimumHeight(ui.dp(48));
        TextView title = ui.text("FishBowl Menu", 17f, palette.titleText, true, false);
        head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button close = ui.headerButton("Close");
        close.setOnClickListener(v -> setDrawerOpen(false));
        head.addView(close, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, ui.dp(34)));
        panel.addView(head, matchWrap());

        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(24));
        sv.addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        // Quick access to the signed-in user's dedicated profile page.
        Button myProfile = ui.button("My Profile", palette.accent, palette.titleText, 15f);
        myProfile.setOnClickListener(v -> {
            setDrawerOpen(false);
            String uid = myUid();
            if (uid != null) showUserProfile(uid);
        });
        LinearLayout.LayoutParams myProfileLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(46));
        myProfileLp.bottomMargin = ui.dp(8);
        col.addView(myProfile, myProfileLp);

        // ---- User Customization (collapsed by default, like desktop) ----
        customizeBody = new LinearLayout(this);
        customizeBody.setOrientation(LinearLayout.VERTICAL);
        customizeBody.setPadding(ui.dp(2), 0, ui.dp(2), ui.dp(4));

        customizeBody.addView(ui.caption("Display name"), matchWrap());
        profileNameField = ui.input("Display name", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        profileNameField.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        profileNameField.setText(displayName);
        customizeBody.addView(profileNameField, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(46)));

        customizeBody.addView(ui.caption("Status message"), matchWrap());
        profileStatusField = ui.input("Status message",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        profileStatusField.setText(customStatus);
        customizeBody.addView(profileStatusField, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(46)));

        customizeBody.addView(ui.caption("Username color"), matchWrap());
        customizeBody.addView(buildColorRow(), matchWrap());

        customizeBody.addView(ui.caption("Interface theme"), matchWrap());
        themeButton = ui.button(pendingTheme + "   \u25be", palette.soft, palette.text, 15f);
        themeButton.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        themeButton.setOnClickListener(v -> showThemePicker());
        customizeBody.addView(themeButton, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(46)));

        Button save = ui.button("Save profile", palette.accent, palette.titleText, 15f);
        save.setOnClickListener(v -> saveProfile());
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(46));
        saveLp.topMargin = ui.dp(14);
        customizeBody.addView(save, saveLp);
        col.addView(buildSection("User Customization", customizeBody, false, 0), sectionLp());

        // ---- People Online ----
        drawerOnline = new LinearLayout(this);
        drawerOnline.setOrientation(LinearLayout.VERTICAL);
        col.addView(buildSection("People Online", drawerOnline, true, 1), sectionLp());

        // ---- Friends ----
        drawerFriends = new LinearLayout(this);
        drawerFriends.setOrientation(LinearLayout.VERTICAL);
        col.addView(buildSection("Friends", drawerFriends, false, 2), sectionLp());

        // ---- Topic Rooms (open by default on phones - it is what you reach for most) ----
        drawerRooms = new LinearLayout(this);
        drawerRooms.setOrientation(LinearLayout.VERTICAL);
        col.addView(buildSection("Topic Rooms", drawerRooms, true, 0), sectionLp());

        panel.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return panel;
    }

    /** A desktop sidebar section: raised card, gradient header with [+]/[-] toggle, collapsible body. */
    private LinearLayout buildSection(String title, final View body, boolean open, int badgeSlot) {
        final Ui.Header h = ui.sectionHeader(title);
        if (badgeSlot == 1) onlineBadge = h.badge;
        if (badgeSlot == 2) friendsBadge = h.badge;
        body.setVisibility(open ? View.VISIBLE : View.GONE);
        h.toggle.setText(open ? "\u2212" : "+");
        h.view.setOnClickListener(v -> {
            boolean show = body.getVisibility() != View.VISIBLE;
            body.setVisibility(show ? View.VISIBLE : View.GONE);
            h.toggle.setText(show ? "\u2212" : "+");
        });
        LinearLayout card = ui.card();
        card.addView(h.view, matchWrap());
        LinearLayout.LayoutParams bl = matchWrap();
        bl.topMargin = ui.dp(6);
        card.addView(body, bl);
        return card;
    }


    /** Eight tappable colour swatches instead of a drop-down: one tap, always visible. */
    private View buildColorRow() {
        colorSwatches.clear();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < COLOR_VALUES.length; i++) {
            final String hex = COLOR_VALUES[i];
            TextView sw = new TextView(this);
            sw.setGravity(Gravity.CENTER);
            sw.setTextSize(16f);
            sw.setTypeface(Typeface.DEFAULT_BOLD);
            sw.setTag(hex);
            sw.setContentDescription(COLOR_NAMES[i]);
            sw.setOnClickListener(v -> {
                pendingColor = hex;
                updateColorSwatches();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ui.dp(38), 1f);
            lp.setMargins(ui.dp(2), 0, ui.dp(2), 0);
            row.addView(sw, lp);
            colorSwatches.add(sw);
        }
        updateColorSwatches();
        return row;
    }

    private void updateColorSwatches() {
        for (TextView sw : colorSwatches) {
            String hex = String.valueOf(sw.getTag());
            int color = Ui.parseColor(hex, Color.BLUE);
            boolean selected = hex.equalsIgnoreCase(pendingColor);
            sw.setBackground(selected ? ui.sunken(color) : ui.raised(color));
            sw.setText(selected ? "\u2713" : "");
            sw.setTextColor(Palette.luminance(color) > 0.6f ? Color.BLACK : Color.WHITE);
        }
    }

    private void showThemePicker() {
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final Dialog dialog = windowDialog("Interface theme", wrapInScroll(list));

        for (final Palette p : Palette.ALL) {
            LinearLayout row = ui.row();
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setMinimumHeight(ui.dp(46));

            View chip = new View(this);
            chip.setBackground(new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{p.accent, p.accentLight}));
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(24));
            chipLp.rightMargin = ui.dp(12);
            row.addView(chip, chipLp);

            boolean selected = p.name.equalsIgnoreCase(pendingTheme);
            TextView label = ui.text(p.name, 15f, palette.text, selected, false);
            row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            if (selected) {
                row.addView(ui.text("\u2713", 16f, palette.link, true, false));
            }
            row.setOnClickListener(v -> {
                pendingTheme = p.name;
                if (themeButton != null) themeButton.setText(pendingTheme + "   \u25be");
                dialog.dismiss();
            });
            LinearLayout.LayoutParams rowLp = matchWrap();
            rowLp.bottomMargin = ui.dp(4);
            list.addView(row, rowLp);
        }
        showDialog(dialog);
    }

    private View wrapInScroll(View content) {
        ScrollView sv = new ScrollView(this);
        sv.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.55f);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, maxHeight));
        return sv;
    }

    private void saveProfile() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            showAuth(false);
            return;
        }
        final String newName = textOf(profileNameField).trim();
        final String newStatus = textOf(profileStatusField).trim();
        if (newName.length() < 2 || newName.length() > 24) {
            toast("Display name must be 2 to 24 characters.");
            return;
        }
        final String newColor = pendingColor;
        final String newTheme = pendingTheme;

        Map<String, Object> updates = new HashMap<>();
        updates.put("displayName", newName);
        updates.put("status", newStatus);
        updates.put("color", newColor);
        updates.put("theme", newTheme);
        hideKeyboard();
        database.getReference("users").child(user.getUid()).updateChildren(updates)
                .addOnSuccessListener(v -> {
                    boolean themeChanged = !newTheme.equalsIgnoreCase(activeTheme);
                    displayName = newName;
                    customStatus = newStatus;
                    usernameColor = newColor;
                    activeTheme = newTheme;
                    toast("Profile saved.");
                    if (themeChanged) {
                        palette = Palette.byName(activeTheme);
                        showChat(); // rebuild the UI in the new theme
                    } else {
                        updateRoomLabel();
                        setDrawerOpen(false);
                    }
                })
                .addOnFailureListener(e -> toast(databaseFailureMessage(e)));
    }

    private void setDrawerOpen(boolean open) {
        if (drawerPanel == null || drawerScrim == null) return;
        final View panel = drawerPanel;
        final View scrim = drawerScrim;
        boolean visible = panel.getVisibility() == View.VISIBLE;
        if (open == visible && open == drawerOpen) return;
        drawerOpen = open;
        final int w = panel.getLayoutParams().width;
        if (open) {
            hideKeyboard();
            refreshDrawerLists();
            scrim.setAlpha(0f);
            scrim.setVisibility(View.VISIBLE);
            panel.setTranslationX(-w);
            panel.setVisibility(View.VISIBLE);
            scrim.animate().alpha(1f).setDuration(160).start();
            panel.animate().translationX(0f).setDuration(180).start();
        } else {
            hideKeyboard();
            scrim.animate().alpha(0f).setDuration(140)
                    .withEndAction(() -> {
                        if (!drawerOpen) scrim.setVisibility(View.GONE);
                    }).start();
            panel.animate().translationX(-w).setDuration(160)
                    .withEndAction(() -> {
                        if (!drawerOpen) panel.setVisibility(View.GONE);
                    }).start();
        }
    }

    private void refreshDrawerLists() {
        if (drawerRooms == null || drawerFriends == null || drawerOnline == null) return;
        final String me = myUid();

        // ---- topic rooms ----
        drawerRooms.removeAllViews();
        for (int i = 0; i < ROOM_IDS.length; i++) {
            final String id = ROOM_IDS[i];
            boolean active = id.equals(activeRoom);
            Button b = ui.button((active ? "\u25b6  " : "     ") + ROOM_NAMES[i],
                    palette.soft, active ? palette.link : palette.text, 15f);
            if (active) b.setBackground(ui.sunken(palette.soft));
            b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            b.setOnClickListener(v -> switchRoom(id));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(46));
            lp.bottomMargin = ui.dp(4);
            drawerRooms.addView(b, lp);
        }

        // ---- friends ----
        drawerFriends.removeAllViews();
        setBadge(friendsBadge, friendIds.size());
        if (friendIds.isEmpty()) {
            drawerFriends.addView(emptyNote("No friends yet. Tap a chat name and choose Friend."), matchWrap());
        } else {
            for (String uid : sortedByName(friendIds)) {
                drawerFriends.addView(personRow(uid), personLp());
            }
        }

        // ---- people online ----
        drawerOnline.removeAllViews();
        List<String> online = new ArrayList<>();
        for (Map.Entry<String, Presence> e : presence.entrySet()) {
            if (e.getValue().online && !e.getKey().equals(me)) online.add(e.getKey());
        }
        setBadge(onlineBadge, online.size());
        if (online.isEmpty()) {
            drawerOnline.addView(emptyNote("No other users are online right now."), matchWrap());
        } else {
            for (String uid : sortedByName(online)) {
                drawerOnline.addView(personRow(uid), personLp());
            }
        }
    }

    private void setBadge(TextView badge, int count) {
        if (badge == null) return;
        badge.setText(String.valueOf(count));
        badge.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
    }


    private TextView emptyNote(String s) {
        TextView t = ui.body(s);
        t.setTextSize(13f);
        t.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6));
        return t;
    }

    private List<String> sortedByName(Set<String> ids) {
        return sortedByName(new ArrayList<>(ids));
    }

    private List<String> sortedByName(List<String> ids) {
        Collections.sort(ids, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return nameOf(a).toLowerCase(Locale.ROOT).compareTo(nameOf(b).toLowerCase(Locale.ROOT));
            }
        });
        return ids;
    }

    private LinearLayout.LayoutParams personLp() {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = ui.dp(4);
        return lp;
    }

    private View personRow(final String uid) {
        UserProfile prof = userProfiles.get(uid);
        Presence pr = presence.get(uid);
        boolean online = pr != null && pr.online;

        LinearLayout row = ui.sunkenRow();
        row.setMinimumHeight(ui.dp(52));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        int nameColor = Palette.readable(Ui.parseColor(prof != null ? prof.color : DEFAULT_COLOR, Color.BLUE),
                palette.input);
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append(online ? "\u25cf" : "\u25cb");
        sb.setSpan(new ForegroundColorSpan(online ? Color.rgb(22, 128, 42) : palette.border),
                0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append("  ");
        int start = sb.length();
        sb.append(nameOf(uid));
        sb.setSpan(new ForegroundColorSpan(nameColor), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView name = new TextView(this);
        name.setText(sb);
        name.setTextSize(15f);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(name, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // Tag next to the name (desktop shows a tag chip here): where they are, or Offline.
        TextView tag = ui.chip(online ? roomName(pr.room) : "Offline", palette.soft, palette.link, palette.border);
        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tagLp.leftMargin = ui.dp(8);
        top.addView(tag, tagLp);
        row.addView(top, matchWrap());

        if (prof != null && !TextUtils.isEmpty(prof.status)) {
            TextView line3 = ui.text(prof.status, 12f, palette.text, false, false);
            line3.setTypeface(Typeface.SANS_SERIF, Typeface.ITALIC);
            line3.setSingleLine(true);
            line3.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams l3 = matchWrap();
            l3.topMargin = ui.dp(3);
            row.addView(line3, l3);
        }
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(1));
        dl.topMargin = ui.dp(5);
        row.addView(new DottedLine(this, palette.border), dl);

        row.setOnClickListener(v -> showUserActions(uid, null));
        return row;
    }


    // ====================================================================================
    // Messages
    // ====================================================================================

    private void updateRoomLabel() {
        if (roomLabelView != null) {
            roomLabelView.setText("Room: " + roomName(activeRoom));
        }
        if (statusView != null) {
            SpannableStringBuilder sb = new SpannableStringBuilder("\u25cf ");
            sb.setSpan(new ForegroundColorSpan(connected ? Color.rgb(22, 163, 74) : Color.rgb(192, 24, 43)),
                    0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(connected ? "Connected" : "Connecting\u2026");
            statusView.setText(sb);
        }
    }


    private void renderMessages() {
        if (messageList == null) return;
        messageList.removeAllViews();
        welcomeView = null;
        boolean any = false;
        for (ChatMessage m : messages) {
            if (addMessageView(m)) any = true;
        }
        if (!any) showWelcome();
        scrollToBottom();
    }

    private void showWelcome() {
        // Same shape as the desktop's first line: [00:00:00]  System:  *** Welcome ... ***
        int timeColor = Palette.readable(Color.rgb(179, 38, 38), palette.surface);
        int sysColor = Palette.readable(Color.rgb(23, 69, 165), palette.surface);
        int msgColor = Palette.readable(Color.rgb(255, 0, 255), palette.surface);

        SpannableStringBuilder sb = new SpannableStringBuilder();
        int t0 = sb.length();
        sb.append("[00:00:00]  ");
        sb.setSpan(new ForegroundColorSpan(timeColor), t0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new TypefaceSpan("monospace"), t0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new RelativeSizeSpan(0.82f), t0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int n0 = sb.length();
        sb.append("System:");
        sb.setSpan(new ForegroundColorSpan(sysColor), n0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(Typeface.BOLD), n0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int m0 = sb.length();
        sb.append("  *** Welcome to FishBowl Public Chat. Say hello to the room! ***");
        sb.setSpan(new ForegroundColorSpan(msgColor), m0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(Typeface.ITALIC), m0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        welcomeView = new TextView(this);
        welcomeView.setText(sb);
        welcomeView.setTextSize(15f);
        welcomeView.setLineSpacing(ui.dp(1), 1.05f);
        welcomeView.setPadding(ui.dp(4), ui.dp(7), ui.dp(4), ui.dp(7));
        messageList.addView(welcomeView, matchWrap());
    }


    /** Appends one message (and a dotted divider before it). Returns false if it was hidden (blocked). */
    private boolean addMessageView(final ChatMessage m) {
        if (messageList == null || blockedIds.contains(m.uid)) return false;
        if (welcomeView != null) {
            messageList.removeView(welcomeView);
            welcomeView = null;
        }
        if (messageList.getChildCount() > 0) {
            messageList.addView(new DottedLine(this, palette.border),
                    new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(1)));
        }

        UserProfile prof = userProfiles.get(m.uid);
        int nameColor = Palette.readable(
                Ui.parseColor(prof != null ? prof.color : DEFAULT_COLOR, Color.BLUE), palette.surface);
        int timeColor = Palette.readable(Color.rgb(179, 38, 38), palette.surface);

        SpannableStringBuilder sb = new SpannableStringBuilder();
        int t0 = sb.length();
        sb.append("[").append(timeFormat.format(new Date(m.createdAt))).append("] ");
        sb.setSpan(new ForegroundColorSpan(timeColor), t0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new TypefaceSpan("monospace"), t0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new RelativeSizeSpan(0.82f), t0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        int n0 = sb.length();
        String shownName = TextUtils.isEmpty(m.displayName) ? nameOf(m.uid) : m.displayName;
        sb.append(shownName);
        sb.setSpan(new ForegroundColorSpan(nameColor), n0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(Typeface.BOLD), n0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ClickableSpan() {
            @Override
            public void onClick(View widget) {
                showUserActions(m.uid, m.text);
            }

            @Override
            public void updateDrawState(TextPaint ds) {
                ds.setUnderlineText(false);
            }
        }, n0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(":  ").append(m.text);

        TextView tv = new TextView(this);
        tv.setText(sb);
        tv.setTextColor(palette.text);
        tv.setTextSize(15f);
        tv.setLineSpacing(ui.dp(1), 1.05f);
        tv.setPadding(ui.dp(4), ui.dp(7), ui.dp(4), ui.dp(7));
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        tv.setHighlightColor(Color.TRANSPARENT);
        tv.setFocusable(false);
        tv.setFocusableInTouchMode(false);
        tv.setOnLongClickListener(v -> {
            showUserActions(m.uid, m.text);
            return true;
        });
        messageList.addView(tv, matchWrap());
        String mediaUrl = !TextUtils.isEmpty(m.imageUrl) ? m.imageUrl : extractGifUrl(m.text);
        if (!TextUtils.isEmpty(mediaUrl)) {
            ImageView media = new ImageView(this);
            media.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            media.setAdjustViewBounds(true);
            LinearLayout.LayoutParams mediaLp = new LinearLayout.LayoutParams(ui.dp(260), ui.dp(190));
            mediaLp.leftMargin = ui.dp(8);
            mediaLp.bottomMargin = ui.dp(8);
            messageList.addView(media, mediaLp);
            Glide.with(this).load(mediaUrl).diskCacheStrategy(DiskCacheStrategy.ALL)
                    .placeholder(new ColorDrawable(palette.soft)).into(media);
            if (!TextUtils.isEmpty(m.imageUrl)) tv.setText(sb.toString().replace(m.text, "📷 Photo"));
        }
        return true;
    }

    private boolean isNearBottom() {
        if (scroll == null || scroll.getChildCount() == 0) return true;
        View child = scroll.getChildAt(0);
        int distance = child.getBottom() - (scroll.getScrollY() + scroll.getHeight());
        return distance < ui.dp(140);
    }

    private void scrollToBottom() {
        if (scroll == null) return;
        final ScrollView sv = scroll;
        sv.post(() -> {
            if (sv.getChildCount() == 0) return;
            int target = sv.getChildAt(0).getBottom() - sv.getHeight() + sv.getPaddingBottom();
            sv.scrollTo(0, Math.max(0, target));
        });
    }

    private void sendMessage() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            showAuth(false);
            return;
        }
        if (composer == null || messagesRef == null) return;
        final String text = composer.getText().toString().trim();
        if (TextUtils.isEmpty(text)) return;
        if (text.length() > MAX_MESSAGE_LENGTH) {
            toast("Messages can be up to 500 characters.");
            return;
        }
        Map<String, Object> message = new HashMap<>();
        message.put("uid", user.getUid());
        message.put("displayName", displayName);
        message.put("text", text);
        message.put("createdAt", ServerValue.TIMESTAMP);

        composer.setText(""); // clear right away; restored below if the write is rejected
        messagesRef.push().setValue(message)
                .addOnSuccessListener(v -> { if (myPresenceRef != null) myPresenceRef.child("updatedAt").setValue(ServerValue.TIMESTAMP); })
                .addOnFailureListener(e -> {
                    toast(databaseFailureMessage(e));
                    if (composer != null && composer.getText().length() == 0) {
                        composer.setText(text);
                        composer.setSelection(text.length());
                    }
                });
    }

    private void chooseChatImage() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(Intent.createChooser(intent, "Choose a picture"), PICK_CHAT_IMAGE); }
        catch (Exception e) { toast("No image picker is available on this device."); }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_CHAT_IMAGE || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (storage == null || messagesRef == null || auth.getCurrentUser() == null) {
            toast("Image sharing is not configured. Enable Firebase Storage first."); return;
        }
        toast("Uploading picture…");
        String uid = myUid();
        String key = java.util.UUID.randomUUID().toString();
        StorageReference ref = storage.getReference().child("chat-images").child(activeRoom).child(uid).child(key);
        ref.putFile(uri).continueWithTask(task -> {
            if (!task.isSuccessful()) throw task.getException();
            return ref.getDownloadUrl();
        }).addOnSuccessListener(download -> {
            Map<String,Object> message = new HashMap<>();
            message.put("uid", uid); message.put("displayName", displayName);
            message.put("text", "📷 Photo"); message.put("imageUrl", download.toString());
            message.put("createdAt", ServerValue.TIMESTAMP);
            messagesRef.push().setValue(message).addOnSuccessListener(v -> {
                if (myPresenceRef != null) myPresenceRef.child("updatedAt").setValue(ServerValue.TIMESTAMP);
                toast("Picture sent.");
            }).addOnFailureListener(e -> toast("Picture uploaded, but message failed: " + databaseFailureMessage(e)));
        }).addOnFailureListener(e -> toast("Picture upload failed: " + e.getMessage()));
    }

    private String extractGifUrl(String text) {
        if (TextUtils.isEmpty(text)) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://\\S+?\\.gif(?:\\?[^\\s]*)?", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(text);
        return m.find() ? m.group().replaceAll("[),]+$", "") : "";
    }

    private void switchRoom(String roomId) {
        if (roomId.equals(activeRoom)) {
            setDrawerOpen(false);
            return;
        }
        removeMessageListener();
        messages.clear();
        activeRoom = roomId;
        updateRoomLabel();
        renderMessages();
        attachMessageListener();

        if (myPresenceRef != null) {
            Map<String, Object> update = new HashMap<>();
            update.put("room", activeRoom);
            update.put("updatedAt", ServerValue.TIMESTAMP);
            myPresenceRef.updateChildren(update);
        }
        refreshDrawerLists();
        setDrawerOpen(false);
    }

    private boolean purgeExpired() {
        long cutoff = System.currentTimeMillis() - MESSAGE_TTL_MS;
        boolean removed = false;
        for (Iterator<ChatMessage> it = messages.iterator(); it.hasNext(); ) {
            ChatMessage m = it.next();
            if (m.createdAt > 0 && m.createdAt < cutoff) {
                it.remove();
                removed = true;
            }
        }
        return removed;
    }

    // ====================================================================================
    // People: profile / friend / block
    // ====================================================================================

    private void showUserActions(final String uid, final String messageText) {
        if (uid == null) return;
        if (uid.equals(myUid())) {
            showUserProfile(uid);
            return;
        }
        final String name = nameOf(uid);
        final boolean isFriend = friendIds.contains(uid);
        final boolean isBlocked = blockedIds.contains(uid);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        final Dialog dialog = windowDialog(name, body);

        addDialogAction(body, dialog, "View profile", () -> showUserProfile(uid));
        if (!TextUtils.isEmpty(messageText)) {
            addDialogAction(body, dialog, "Copy message", () -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("FishBowl message", messageText));
                    Toast.makeText(MainActivity.this, "Message copied.", Toast.LENGTH_SHORT).show();
                }
            });
        }
        addDialogAction(body, dialog, isFriend ? "Remove friend" : "Friend", () -> toggleFriend(uid));
        addDialogAction(body, dialog, isBlocked ? "Unblock" : "Block", () -> toggleBlock(uid));
        showDialog(dialog);
    }

    private void addDialogAction(LinearLayout body, final Dialog dialog, String label, final Runnable action) {
        Button b = ui.button(label, palette.soft, palette.text, 15f);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        b.setOnClickListener(v -> {
            dialog.dismiss();
            action.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48));
        lp.bottomMargin = ui.dp(6);
        body.addView(b, lp);
    }

    /** Opens the standalone profile Activity so profiles are real pages with normal Back navigation. */
    private void showUserProfile(String uid) {
        if (uid == null || uid.trim().isEmpty()) return;
        Intent intent = new Intent(this, ProfileActivity.class);
        intent.putExtra(ProfileActivity.EXTRA_UID, uid);
        openingProfilePage = true;
        startActivity(intent);
    }

    // Keeps the edit/save click path explicit while preserving the same editor instance.
    private EditText nameFieldSafe(EditText field) { return field; }

    private void saveExpandedProfile(String uid, EditText nameField, EditText photoField, EditText bannerField,
                                     EditText pronounsField, EditText aboutField, EditText interestsField,
                                     EditText hobbiesField, EditText likesField, EditText locationField,
                                     EditText websiteField, EditText statusField, Dialog[] dialogHolder) {
        if (database == null || !uid.equals(myUid())) return;
        String name = textOf(nameField).trim();
        if (name.length() < 2 || name.length() > 24) { toast("Display name must be 2 to 24 characters."); return; }
        Map<String,Object> updates = new HashMap<>();
        updates.put("displayName", name);
        updates.put("photoURL", textOf(photoField).trim());
        updates.put("bannerURL", textOf(bannerField).trim());
        updates.put("pronouns", textOf(pronounsField).trim());
        updates.put("about", textOf(aboutField).trim());
        updates.put("interests", profileValues(textOf(interestsField)));
        updates.put("hobbies", profileValues(textOf(hobbiesField)));
        updates.put("likes", profileValues(textOf(likesField)));
        updates.put("location", textOf(locationField).trim());
        updates.put("website", textOf(websiteField).trim());
        updates.put("status", textOf(statusField).trim());
        if (userProfiles.get(uid) == null || userProfiles.get(uid).joinedAt <= 0) updates.put("createdAt", ServerValue.TIMESTAMP);
        hideKeyboard();
        database.getReference("users").child(uid).updateChildren(updates).addOnSuccessListener(v -> {
            UserProfile u = userProfiles.get(uid); if (u == null) u = new UserProfile();
            u.name = name; u.photoUrl = textOf(photoField).trim(); u.bannerUrl = textOf(bannerField).trim();
            u.pronouns = textOf(pronounsField).trim(); u.about = textOf(aboutField).trim();
            u.interests = profileValues(textOf(interestsField)); u.hobbies = profileValues(textOf(hobbiesField));
            u.likes = profileValues(textOf(likesField)); u.location = textOf(locationField).trim();
            u.website = textOf(websiteField).trim(); u.status = textOf(statusField).trim();
            if (u.joinedAt <= 0) u.joinedAt = System.currentTimeMillis();
            userProfiles.put(uid, u); displayName = name; customStatus = u.status; renderMessages();
            toast("Your profile has been saved.");
            if (dialogHolder != null && dialogHolder[0] != null) { dialogHolder[0].dismiss(); showUserProfile(uid); }
        }).addOnFailureListener(e -> toast("Could not save profile: " + databaseFailureMessage(e)));
    }

    private EditText addProfileEditor(LinearLayout card, String label, String value, boolean multiline) {
        TextView caption = ui.caption(label);
        LinearLayout.LayoutParams captionLp = matchWrap();
        captionLp.topMargin = ui.dp(9);
        card.addView(caption, captionLp);
        int type = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        if (multiline) type |= InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        EditText field = ui.input(label, type);
        field.setText(value == null ? "" : value);
        if (multiline) {
            field.setMinLines(2);
            field.setGravity(Gravity.TOP | Gravity.START);
        }
        card.addView(field, new LinearLayout.LayoutParams(-1, multiline ? ui.dp(82) : ui.dp(46)));
        return field;
    }

    private void saveDedicatedProfile(String uid, EditText nameField, EditText photoField,
                                      EditText pronounsField, EditText aboutField, EditText interestsField,
                                      EditText likesField, EditText statusField, Dialog[] dialogHolder) {
        if (database == null || !uid.equals(myUid())) return;
        String name = textOf(nameField).trim();
        if (name.length() < 2 || name.length() > 24) {
            toast("Display name must be 2 to 24 characters.");
            return;
        }
        Map<String, Object> updates = new HashMap<>();
        updates.put("displayName", name);
        updates.put("photoURL", textOf(photoField).trim());
        updates.put("pronouns", textOf(pronounsField).trim());
        updates.put("about", textOf(aboutField).trim());
        updates.put("interests", profileValues(textOf(interestsField)));
        updates.put("likes", profileValues(textOf(likesField)));
        updates.put("status", textOf(statusField).trim());
        if (userProfiles.get(uid) == null || userProfiles.get(uid).joinedAt <= 0) {
            updates.put("createdAt", ServerValue.TIMESTAMP);
        }
        hideKeyboard();
        database.getReference("users").child(uid).updateChildren(updates)
                .addOnSuccessListener(v -> {
                    UserProfile updated = userProfiles.get(uid);
                    if (updated == null) updated = new UserProfile();
                    updated.name = name;
                    updated.photoUrl = textOf(photoField).trim();
                    updated.pronouns = textOf(pronounsField).trim();
                    updated.about = textOf(aboutField).trim();
                    updated.interests = profileValues(textOf(interestsField));
                    updated.likes = profileValues(textOf(likesField));
                    updated.status = textOf(statusField).trim();
                    if (updated.joinedAt <= 0) updated.joinedAt = System.currentTimeMillis();
                    userProfiles.put(uid, updated);
                    displayName = name;
                    customStatus = updated.status;
                    renderMessages();
                    toast("Your profile has been saved.");
                    if (dialogHolder != null && dialogHolder[0] != null) {
                        dialogHolder[0].dismiss();
                        showUserProfile(uid);
                    }
                })
                .addOnFailureListener(e -> toast("Could not save profile: " + databaseFailureMessage(e)));
    }

    private void addProfileSection(LinearLayout card, String heading, String value) {
        if (TextUtils.isEmpty(value)) return;
        TextView h = ui.heading(heading);
        h.setPadding(0, ui.dp(12), 0, ui.dp(3));
        card.addView(h, matchWrap());
        TextView body = ui.body(value);
        body.setPadding(ui.dp(4), ui.dp(3), ui.dp(4), ui.dp(5));
        card.addView(body, matchWrap());
    }

    private String initialsFor(String value) {
        if (TextUtils.isEmpty(value)) return "?";
        String trimmed = value.trim();
        return trimmed.substring(0, 1).toUpperCase(Locale.getDefault());
    }

    private List<String> profileValues(Object raw) {
        List<String> values = new ArrayList<>();
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                String value = asString(item).trim();
                if (!TextUtils.isEmpty(value)) values.add(value);
            }
        } else if (raw instanceof Map) {
            for (Object item : ((Map<?, ?>) raw).values()) {
                String value = asString(item).trim();
                if (!TextUtils.isEmpty(value) && !value.equalsIgnoreCase("true")) values.add(value);
            }
        } else {
            String text = asString(raw);
            for (String item : text.split("[,\\n]")) {
                String value = item.trim();
                if (!TextUtils.isEmpty(value)) values.add(value);
            }
        }
        return values;
    }

    private String joinProfileValues(List<String> values) {
        StringBuilder out = new StringBuilder();
        for (String value : values) {
            if (out.length() > 0) out.append("  ·  ");
            out.append(value);
        }
        return out.toString();
    }

    private long numberValue(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }

    private void loadProfilePhoto(String url, ImageView target) {
        new Thread(() -> {
            try {
                java.net.URL imageUrl = new java.net.URL(url);
                java.net.HttpURLConnection connection = (java.net.HttpURLConnection) imageUrl.openConnection();
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(7000);
                connection.setInstanceFollowRedirects(true);
                connection.connect();
                android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeStream(connection.getInputStream());
                connection.disconnect();
                if (bitmap != null) runOnUiThread(() -> target.setImageBitmap(bitmap));
            } catch (Exception ignored) { }
        }).start();
    }

    private void toggleFriend(final String uid) {
        String me = myUid();
        if (me == null) return;
        final boolean add = !friendIds.contains(uid);
        database.getReference("friends").child(me).child(uid).setValue(add)
                .addOnSuccessListener(v -> toast(nameOf(uid) + (add ? " added to friends." : " removed from friends.")))
                .addOnFailureListener(e -> toast(databaseFailureMessage(e)));
    }

    private void toggleBlock(final String uid) {
        String me = myUid();
        if (me == null) return;
        final boolean block = !blockedIds.contains(uid);
        database.getReference("blocks").child(me).child(uid).setValue(block)
                .addOnSuccessListener(v -> toast(nameOf(uid) + (block ? " blocked on this account." : " unblocked.")))
                .addOnFailureListener(e -> toast(databaseFailureMessage(e)));
    }

    // ====================================================================================
    // Firebase listeners
    // ====================================================================================

    private void attachMessageListener() {
        if (database == null) return;
        messagesRef = database.getReference("rooms").child(activeRoom).child("messages");
        messagesQuery = messagesRef.orderByChild("createdAt").limitToLast(MESSAGE_LIMIT);
        messageListener = new ChildEventListener() {
            @Override
            public void onChildAdded(DataSnapshot snap, String previousChildName) {
                ChatMessage m = parseMessage(snap);
                if (m == null) return;
                if (System.currentTimeMillis() - m.createdAt > MESSAGE_TTL_MS) return; // expired
                boolean stick = isNearBottom() || m.uid.equals(myUid());
                messages.add(m);
                if (addMessageView(m) && stick) scrollToBottom();
            }

            @Override
            public void onChildChanged(DataSnapshot snap, String previousChildName) {
                ChatMessage updated = parseMessage(snap);
                if (updated == null) return;
                for (int i = 0; i < messages.size(); i++) {
                    if (messages.get(i).key.equals(updated.key)) {
                        messages.set(i, updated);
                        renderMessages();
                        return;
                    }
                }
            }

            @Override
            public void onChildRemoved(DataSnapshot snap) {
                String key = snap.getKey();
                for (int i = 0; i < messages.size(); i++) {
                    if (messages.get(i).key.equals(key)) {
                        messages.remove(i);
                        renderMessages();
                        return;
                    }
                }
            }

            @Override
            public void onChildMoved(DataSnapshot snap, String previousChildName) {
            }

            @Override
            public void onCancelled(DatabaseError error) {
                toast(databaseFailureMessage(error.toException()));
            }
        };
        messagesQuery.addChildEventListener(messageListener);
    }

    private void removeMessageListener() {
        if (messagesQuery != null && messageListener != null) {
            messagesQuery.removeEventListener(messageListener);
        }
        messagesQuery = null;
        messageListener = null;
        messagesRef = null;
    }

    private ChatMessage parseMessage(DataSnapshot snap) {
        String text = asString(snap.child("text").getValue());
        String imageUrl = asString(snap.child("imageUrl").getValue());
        if (TextUtils.isEmpty(text) && TextUtils.isEmpty(imageUrl)) return null;
        Object ts = snap.child("createdAt").getValue();
        long created = (ts instanceof Number) ? ((Number) ts).longValue() : System.currentTimeMillis();
        ChatMessage m = new ChatMessage();
        m.key = String.valueOf(snap.getKey());
        m.uid = asString(snap.child("uid").getValue());
        m.displayName = asString(snap.child("displayName").getValue());
        m.text = text;
        m.imageUrl = imageUrl;
        m.createdAt = created;
        return m;
    }

    private UserProfile readUserProfile(DataSnapshot child) {
        UserProfile p = new UserProfile();
        p.name = asString(child.child("displayName").getValue());
        p.status = asString(child.child("status").getValue());
        String color = asString(child.child("color").getValue());
        p.color = TextUtils.isEmpty(color) ? DEFAULT_COLOR : color;
        String theme = asString(child.child("theme").getValue());
        p.theme = TextUtils.isEmpty(theme) ? DEFAULT_THEME : theme;
        p.photoUrl = asString(child.child("photoURL").getValue());
        p.bannerUrl = asString(child.child("bannerURL").getValue());
        p.hobbies = profileValues(child.child("hobbies").getValue());
        p.location = asString(child.child("location").getValue());
        p.website = asString(child.child("website").getValue());
        if (TextUtils.isEmpty(p.photoUrl)) p.photoUrl = asString(child.child("photoUrl").getValue());
        p.about = asString(child.child("about").getValue());
        if (TextUtils.isEmpty(p.about)) p.about = asString(child.child("bio").getValue());
        p.pronouns = asString(child.child("pronouns").getValue());
        p.interests = profileValues(child.child("interests").getValue());
        p.likes = profileValues(child.child("likes").getValue());
        p.joinedAt = numberValue(child.child("createdAt").getValue());
        if (p.joinedAt <= 0) p.joinedAt = numberValue(child.child("joinedAt").getValue());
        p.badges = profileValues(child.child("badges").getValue());
        return p;
    }

    private void attachDirectoryListeners() {
        final String me = myUid();
        if (me == null || database == null) return;

        usersRef = database.getReference("users");
        usersListener = new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                userProfiles.clear();
                for (DataSnapshot child : snapshot.getChildren()) {
                    UserProfile p = readUserProfile(child);
                    userProfiles.put(String.valueOf(child.getKey()), p);
                }
                UserProfile myProfile = userProfiles.get(me);
                if (myProfile != null) {
                    if (!TextUtils.isEmpty(myProfile.name)) displayName = myProfile.name;
                    customStatus = myProfile.status;
                }
                refreshDrawerLists();
                renderMessages();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                toast("Could not load user profiles. Publish the updated Firebase rules.");
            }
        };
        usersRef.addValueEventListener(usersListener);

        presenceRootRef = database.getReference("presence");
        presenceListener = new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                presence.clear();
                for (DataSnapshot child : snapshot.getChildren()) {
                    Presence p = new Presence();
                    p.online = Boolean.TRUE.equals(child.child("online").getValue());
                    p.room = asString(child.child("room").getValue());
                    p.updatedAt = numberValue(child.child("updatedAt").getValue());
                    presence.put(String.valueOf(child.getKey()), p);
                }
                refreshDrawerLists();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                toast("Could not load who's online. Publish the updated Firebase rules.");
            }
        };
        presenceRootRef.addValueEventListener(presenceListener);

        friendsRef = database.getReference("friends").child(me);
        friendsListener = new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                friendIds.clear();
                for (DataSnapshot child : snapshot.getChildren()) {
                    if (Boolean.TRUE.equals(child.getValue())) friendIds.add(String.valueOf(child.getKey()));
                }
                refreshDrawerLists();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                toast("Could not load friends. Publish the updated Firebase rules.");
            }
        };
        friendsRef.addValueEventListener(friendsListener);

        blocksRef = database.getReference("blocks").child(me);
        blocksListener = new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                blockedIds.clear();
                for (DataSnapshot child : snapshot.getChildren()) {
                    if (Boolean.TRUE.equals(child.getValue())) blockedIds.add(String.valueOf(child.getKey()));
                }
                renderMessages();
                refreshDrawerLists();
            }

            @Override
            public void onCancelled(DatabaseError error) {
                toast("Could not load blocked users. Publish the updated Firebase rules.");
            }
        };
        blocksRef.addValueEventListener(blocksListener);

        connectedRef = database.getReference(".info/connected");
        connectedListener = new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                connected = Boolean.TRUE.equals(snapshot.getValue());
                updateRoomLabel();
            }

            @Override
            public void onCancelled(DatabaseError error) {
            }
        };
        connectedRef.addValueEventListener(connectedListener);
    }

    private void detachDirectoryListeners() {
        if (usersRef != null && usersListener != null) usersRef.removeEventListener(usersListener);
        if (presenceRootRef != null && presenceListener != null) presenceRootRef.removeEventListener(presenceListener);
        if (friendsRef != null && friendsListener != null) friendsRef.removeEventListener(friendsListener);
        if (blocksRef != null && blocksListener != null) blocksRef.removeEventListener(blocksListener);
        if (connectedRef != null && connectedListener != null) connectedRef.removeEventListener(connectedListener);
        usersRef = null;
        presenceRootRef = null;
        friendsRef = null;
        blocksRef = null;
        connectedRef = null;
        usersListener = null;
        presenceListener = null;
        friendsListener = null;
        blocksListener = null;
        connectedListener = null;
        connected = false;
    }

    private void setPresence(boolean online) {
        if (auth == null || database == null) return;
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return;
        myPresenceRef = database.getReference("presence").child(user.getUid());

        Map<String, Object> now = new HashMap<>();
        now.put("online", online);
        now.put("room", activeRoom);
        now.put("updatedAt", ServerValue.TIMESTAMP);

        if (online) {
            Map<String, Object> off = new HashMap<>();
            off.put("online", Boolean.FALSE);
            off.put("room", activeRoom);
            off.put("updatedAt", ServerValue.TIMESTAMP);
            myPresenceRef.onDisconnect().setValue(off);
        }
        myPresenceRef.setValue(now);
        lastActivityPresenceWriteMs = System.currentTimeMillis();
    }

    // ====================================================================================
    // Dialog helper (desktop-style window)
    // ====================================================================================

    private Dialog windowDialog(String title, View body) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(ui.raised(palette.panel, 3));
        root.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(ui.gradient());
        bar.setPadding(ui.dp(12), ui.dp(5), ui.dp(5), ui.dp(5));
        bar.setMinimumHeight(ui.dp(44));
        TextView t = ui.text(title, 16f, palette.titleText, true, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button x = ui.winButton("\u00d7");
        x.setOnClickListener(v -> d.dismiss());
        bar.addView(x, new LinearLayout.LayoutParams(ui.dp(34), ui.dp(30)));
        root.addView(bar, matchWrap());

        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(14));
        holder.addView(body, body.getLayoutParams() != null
                ? body.getLayoutParams() : matchWrap());
        root.addView(holder, matchWrap());

        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        return d;
    }

    private void showDialog(Dialog d) {
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            int screen = getResources().getDisplayMetrics().widthPixels;
            w.setLayout(Math.min(ui.dp(360), screen - ui.dp(32)), WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    // ====================================================================================
    // Small helpers
    // ====================================================================================

    private void applyWindowColors() {
        Window w = getWindow();
        w.setStatusBarColor(palette.accent);
        w.setNavigationBarColor(palette.panel);
        View decor = w.getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (Build.VERSION.SDK_INT >= 26) {
            if (Palette.luminance(palette.panel) > 0.6f) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        decor.setSystemUiVisibility(flags);
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private String myUid() {
        if (auth == null) return null;
        FirebaseUser u = auth.getCurrentUser();
        return u == null ? null : u.getUid();
    }

    private String nameOf(String uid) {
        UserProfile p = userProfiles.get(uid);
        return (p != null && !TextUtils.isEmpty(p.name)) ? p.name : "FishBowl user";
    }

    private String roomName(String roomId) {
        for (int i = 0; i < ROOM_IDS.length; i++) {
            if (ROOM_IDS[i].equals(roomId)) return ROOM_NAMES[i];
        }
        return "General";
    }

    private static String asString(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static String textOf(EditText e) {
        return e == null ? "" : e.getText().toString();
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams fieldParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(48));
        lp.bottomMargin = ui.dp(10);
        return lp;
    }

    private LinearLayout.LayoutParams sectionLp() {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = ui.dp(8);
        return lp;
    }


    private String authFailureMessage(Exception e) {
        String message = String.valueOf(e.getMessage()).toUpperCase(Locale.ROOT);
        String code = (e instanceof FirebaseAuthException)
                ? String.valueOf(((FirebaseAuthException) e).getErrorCode()).toUpperCase(Locale.ROOT) : "";
        String key = code + " " + message;
        if (key.contains("CONFIGURATION_NOT_FOUND")) {
            return "Firebase Authentication has not been set up for this project. In Firebase Console, open "
                    + "Authentication, click Get started, then enable Email/Password under Sign-in method and save.";
        }
        if (key.contains("OPERATION_NOT_ALLOWED")) {
            return "Email/password sign-in is disabled. In Firebase Console, open Authentication > Sign-in method, "
                    + "enable Email/Password, and save.";
        }
        if (key.contains("EMAIL_ALREADY_IN_USE")) return "That email already has an account. Choose Sign in instead.";
        if (key.contains("INVALID_EMAIL")) return "Enter a valid email address.";
        if (key.contains("WEAK_PASSWORD")) return "Choose a stronger password with at least 6 characters.";
        if (key.contains("INVALID_LOGIN_CREDENTIALS") || key.contains("INVALID_CREDENTIAL")
                || key.contains("WRONG_PASSWORD") || key.contains("USER_NOT_FOUND")) {
            return "Email or password did not match. Check both, or create a new account.";
        }
        if (e instanceof FirebaseNetworkException) {
            return "Could not reach Firebase. Check your internet connection and try again.";
        }
        String localized = e.getLocalizedMessage();
        return TextUtils.isEmpty(localized)
                ? "Sign-in failed. Check the Firebase Authentication setup and try again." : localized;
    }

    private String databaseFailureMessage(Exception e) {
        String message = (e == null ? "" : String.valueOf(e.getMessage())).toLowerCase(Locale.ROOT);
        if (message.contains("permission_denied") || message.contains("permission denied")) {
            return "Firebase blocked chat access. In Realtime Database > Rules, publish the "
                    + "database.rules.json file from the setup package.";
        }
        if (message.contains("network") || message.contains("offline") || message.contains("unavailable")
                || message.contains("disconnected") || message.contains("timed out")) {
            return "Could not reach Firebase. Check your internet connection and try again.";
        }
        return "Could not access the Firebase chat database. Check that Realtime Database is created "
                + "and the setup rules are published.";
    }

    // ====================================================================================
    // Data holders
    // ====================================================================================

    private static final class ChatMessage {
        String key = "";
        String uid = "";
        String displayName = "";
        String text = "";
        String imageUrl = "";
        long createdAt;
    }

    private static final class UserProfile {
        String name = "";
        String status = "";
        String color = DEFAULT_COLOR;
        String theme = DEFAULT_THEME;
        String photoUrl = "";
        String bannerUrl = "";
        String location = "";
        String website = "";
        String about = "";
        String pronouns = "";
        List<String> interests = new ArrayList<>();
        List<String> hobbies = new ArrayList<>();
        List<String> likes = new ArrayList<>();
        List<String> badges = new ArrayList<>();
        long joinedAt;
    }

    private static final class Presence {
        boolean online;
        String room = "";
        long updatedAt;
    }
}
