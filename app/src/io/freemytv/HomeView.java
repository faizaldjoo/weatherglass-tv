package io.freemytv;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.tv.TvInputManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * The home screen, styled after the Apple TV app with the macOS 27 glass:
 *  - at the top left, the "For You" title and the tabs (Explore, Movies, Shows); at the top right, icon-only glass
 *    buttons (Live TV, HDMI Inputs, Settings), with the focused one's name below it, and the small crypto quotes
 *    (logo + price) at the right end of the tab row;
 *  - three cards with the titles recommended for right now in the selected tab (Recs, from TMDB); the background is
 *    the first card's photo, heavily blurred and almost white (Backdrop); without one, a light gradient;
 *  - at the bottom, the glass shelf with the apps (icons in each brand's color, like the tvOS Dock; the focused one
 *    grows);
 *  - ↓ on the shelf: everything moves up and the bottom drawer appears (inputs, shortcuts, weather for the next hours
 *    and quotes with the 24 h change); the background lightens (darkens at night). ↑ or Back closes it;
 *  - from sunset to sunrise, a night look: dark background, smoked glass and white text.
 * Measurements are in a 1920×1080 space (k = width / 1920). The screen is split into layers so the TV's weak GPU only
 * redraws what changed.
 */
final class HomeView extends ViewGroup implements Choreographer.FrameCallback, HomeData.Listener, Recs.Listener {
    // tvOS grid (Human Interface Guidelines): content inside the safe area, 80 px from the sides and 60 from top and
    // bottom; 40 px between items; 7 columns of 217 px (the apps). The shelf glass extends 36 px past the tiles (the
    // same padding on all four sides) and the tile corners are concentric with it (glass radius = radius + padding).
    private static final float MARGIN = 80, CONTENT_R = 1840;
    // Hero, anchored at the bottom (a two-line title grows upward).
    private static final float HERO_TITLE_W = 900;
    // Shelf: tiles with corners concentric with the glass (glass radius = tile radius + padding).
    // Shelf like the tvOS 27 Dock: icons in each brand's color, 48 apart, and the glass bar hugging them with 40 of
    // padding (the focused icon grows 20% without touching its edge). The icons are 16:9, the shape of the apps' TV
    // banners, so those are never stretched: up to 224 × 126, 178 × 100 with eight apps.
    private static final float SHELF_PAD = 40, TILE_GAP = 48, CAMERA_GAP = 28;
    private static final float TILE_RADIUS = 22;
    // Tile focus (Apple TV style): it grows from the center and its shadow drops (it "rises" toward the viewer).
    private static final float FOCUS_GROW = 0.2f;
    // Corner capsule.
    // Corner capsule: the height and top offset of the tvOS tab bar (68 and 46).
    private static final float CAPSULE_TOP = 46, CAPSULE_H = 68, BUTTON = 56;
    // Bottom drawer (measured with it open; everything moves up by SHIFT).
    private static final float SHIFT = 560, ROW_TITLE = 518, ROW_TOP = 540, ROW_H = 126, CARDS_TOP = 708, CARDS_H = 300;
    // "All Apps" sheet.
    private static final int COLUMNS = 5, VISIBLE_ROWS = 3;
    private static final float GRID_W = 300, GRID_H = 169, GRID_GAP = 40, GRID_ROW = 239, GRID_TOP = 196, GRID_RADIUS = 22;
    private static final int SMOKE = 0xFF111113, INK = 0xFF1C1C1E, WHITE = 0xFFF5F5F7;
    private static final long TOAST_MS = 6000, FADE_MS = 800;
    /** Blur radii of the shadow and shadowDeep paints (Shadows needs them to draw the same blur on older TVs). */
    private static final float SHADOW_BLUR = 26, DEEP_BLUR = 30;
    private static final int SKY = 0, HERO = 1, STATUS = 2, PLATTER = 3, TILES = 4, DRAWER = 5, SHEET = 6, TOAST = 7, WET = 8;
    private static final int Z_STATUS = 0, Z_HERO = 1, Z_SHELF = 2, Z_DRAWER = 3;
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor();
    // Light design (the L_ constants): title, tab bar, three recommendation cards and the shelf.
    // The tab bar is a 68 px capsule; the cards sit on the 5-column grid (the wide one spans 3).
    private static final float L_TITLE_BASE = 130, L_TABBAR_TOP = 158, L_TABBAR_H = 68, L_CARDS_TOP = 262, L_CARD_H = 442;
    private static final float L_TALL_W = 320, L_CARD_GAP = 40, L_BUTTON = 68, L_BUTTON_GAP = 20, L_BUTTON_CY = 103;
    private static final float L_PLATTER_TOP = 814, L_TILE_H = 126;
    private static final float L_DATE_BASE = 330, L_CLOCK_BASE = 540, L_WEATHER_BASE = 626, L_QUOTES_BASE = 694;
    private static final int L_INK = 0xFF1D1D1F, L_DIM = 0xFF6E6E73, L_FAINT = 0xFF8E8E93;
    /** The categories come first in the top row (0 to 3), then the corner buttons; the row holds up to ROW_MAX films. */
    private static final int CATS = 4, ROW_MAX = 15;
    private static final int Z_TOP = 4, Z_CARDS = 5;

    private final Activity activity;
    private final Scene scene = new Scene();
    /** The live weather sky behind everything (Home Settings > Wallpaper), in place of the picks' photos. */
    private final WeatherSky weatherSky = new WeatherSky();
    private final InkSky inkSky = new InkSky(weatherSky);
    /**
     * Android 10 and 11 at 1080p: the live wallpaper is drawn at 720p into a layer of its own and stretched, at 30 frames a second while it
     * slides; the clock, the texts and the shelf stay at the screen's size. Two TVs with a Mali-G31 needed ~25 ms a frame without it.
     */
    private float skyScale = 1;
    private static final float SLIDE_END = 0.008f;   // what is left of a slide then is under half a pixel, even up close
    private final Splashes splashes = new Splashes();   // the rain on the shelf's glass
    private final RectF quotesChip = new RectF();       // the rates' glass above the shelf, as it is on screen (empty: not there)
    private int wetNow;                                 // what its layer shows: 0 nothing, 1 drops at rest, 2 falling rain
    private long wetAt;
    private float wetFlying = 1;                        // the splashes step aside while the focus moves: less to look at, and to draw
    private final Recording skyLayer = Recording.create("sky");
    private boolean skyLayerOn, skyReuse;   // its layer holds a frame; only the veil over it changes: that frame does
    private final LastLook lastLook = new LastLook();   // stands in for the live scene until its images are back
    private final Runnable letGo = this::letSkyGo;
    private boolean skyOwed;                // the last step of a slide wasn't drawn yet
    private int inkGlass;   // the glass color last set for the ink wallpaper
    private float skyParallax, skyParallaxTarget;
    /** The sky's own day ⇄ night (sunset to sunrise): a rainy day turns the text white, but the sky stays a day sky. */
    private float skyNight = -1;
    private long skyDrawnAt;
    private final HomeData data;
    private final Recs recs;
    private final Click click;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SharedPreferences ui;
    private final TvInputManager tvInputs;
    private final Spoken spoken = new Spoken(this, new Spoken.Source() {
        @Override public void items(List<Integer> out) { a11yItems(out); }
        @Override public String text(int id) { return a11yText(id); }
        @Override public boolean bounds(int id, Rect out) { return a11yBounds(id, out); }
        @Override public int focused() { return a11yFocused(); }
        @Override public void focus(int id) { a11yFocus(id); }
        @Override public void click(int id) { activate(); }
        @Override public boolean clickable(int id) { return (id - 1) / 1000 != WIDGETS; }
    });
    private final RectF a11yRect = new RectF();
    private final Layer sky, heroLayer, status, platter, wet, tiles, drawerLayer, sheetLayer, toastLayer;
    private int zone = Z_SHELF;

    // Night look (like Apple's "Automatic" appearance): darker from sunset to sunrise, with a 2 s transition.
    private static final long NIGHT_MS = 2000;
    private boolean nightTarget;
    private float night, nightFrom;     // 0 = day, 1 = night
    private long nightAt;
    private final int[] glassNight = new int[Backdrop.GW * Backdrop.GH], frostNight = new int[Backdrop.FW * Backdrop.FH];
    private final int[] neutralGlassPx = new int[Backdrop.GW * Backdrop.GH], neutralFrostPx = new int[Backdrop.FW * Backdrop.FH];
    private boolean nightPair;          // the glass holds both photos (day and night), blended by `night`
    private Shader nightGradient;

    // At the top: tabs (0 to 2) and icon-only buttons (3 to 5); the three cards
    private int tab, topIndex, cardIndex;
    private int widgetIndex;    // with TalkBack on, the drawer's weather (0) or quotes (1) card can take the focus
    private List<Recs.Pick> cards = new ArrayList<>();
    private final Spring[] topFocus = new Spring[7];
    private final RectF[] topRects = new RectF[7];   // the 3 tabs, then the corner buttons (sound, Live TV, HDMI, Settings)
    private final Spring[] cardFocus = new Spring[ROW_MAX];
    private final RectF[] cardRects = new RectF[ROW_MAX];
    private final List<HomeApps.Item> lightButtons = new ArrayList<>();
    // For You on the Movie wallpaper (the prototype's layout at 1920 × 1080): the category pill level with the buttons,
    // the film's text on the left, the row over the shelf, the artwork on the right
    private static final float FY_PILL_H = 72, FY_CAT_H = 56, FY_CAT_PAD = 26, FY_DECK_TOP = 176, FY_DECK_W = 560,
            FY_DECK_H = 360, FY_CARD_PAD = 44,
            FY_ART_X = 0, FY_ART_W = 1920, FY_ART_H = 1080, FY_PRAYER_CY = 176;
    private static final int FY_BASE = 0xFF0D0F15, FY_SOFT = 0xBDFFFFFF;
    private static final long ART_FADE_MS = 900, DECK_MS = 500, BREATHE_MS = 22_000;
    private final RectF catPill = new RectF(), catLight = new RectF(), capsule = new RectF();
    private final Spring catSlide = new Spring(0.3f, 0.86f, 0), catSlideW = new Spring(0.3f, 0.86f, 0);
    private Paint fyCat, fyMeta, fyBadge, fyChip, fyClock, fyCapsule, fyPrayer, fyService;
    private TextPaint fyTitle, fyStory;
    private final Paint fyRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Recs.Pick bill;            // the film on the billboard
    private int deckIndex, deckTab = -1, deckFrom = -1;   // the deck's last top card; where it came from
    private long deckAt;
    private Recs.Art artFrom, artTo;
    private long artFadeAt;
    private LinearGradient fyWashShader, fyFadeShader, fyRimShader, fySheenShader;
    private final Matrix fyMatrix = new Matrix(), artMatrix = new Matrix();
    private final Paint fyPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint fyShade = new Paint(Paint.DITHER_FLAG);
    private float fyShaderK = -1;
    private String capTemp = "", capCity = "", capSymbol = "", capLang = "";
    private long capWeatherAt = -2;
    private int capPrefs = -1;
    private final Map<String, Bitmap> serviceLogos = new HashMap<>();
    private Paint lTitle, lTab, lTabOn, lCardTitle, lCardMeta, lQuote, lTip, lDate, lClock, lWeather, lClockQuote, lWave;
    private Shader lightGradient;

    // Shelf
    private List<HomeApps.Item> shelf = new ArrayList<>();
    private Spring[] tileFocus = new Spring[0];
    private RectF[] tileRects = new RectF[0];
    private final Map<String, Bitmap> crispLogos = new HashMap<>();   // logos already sized for the focused tile
    /** Each app's tile like its Apple TV icon: brand colors (top, bottom) and logo (0 = as is, 1 = white, 2 = dark). */
    private static final Map<String, int[]> TILE_STYLE = new HashMap<>();
    static {
        TILE_STYLE.put("netflix", new int[] {0xFF0A0A0A, 0xFF000000, 0});
        TILE_STYLE.put("youtube", new int[] {0xFF1C1C1E, 0xFF09090A, 0});
        TILE_STYLE.put("globoplay", new int[] {0xFFFF8A1F, 0xFFFF2D5A, 1});
        TILE_STYLE.put("prime", new int[] {0xFF2AA8FF, 0xFF0A68D4, 1});
        TILE_STYLE.put("disney", new int[] {0xFF173584, 0xFF08143F, 0});
        TILE_STYLE.put("max", new int[] {0xFF5C30E8, 0xFF221684, 0});
        TILE_STYLE.put("appletv", new int[] {0xFF1C1C1E, 0xFF000000, 0});
    }
    private final android.graphics.PorterDuffColorFilter whiteLogo =
            new android.graphics.PorterDuffColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_IN);
    private final RectF platterRect = new RectF();
    private final RectF cameraRect = new RectF();   // the camera's own glass, right of the apps (empty: no camera)
    private HomeApps.Item camera;                   // config.properties cctv_url, made once
    private CameraThumb cameraThumb;                // its still picture for the tile
    private CameraPopup cameraPopup;                // the camera live over the home screen (OK on its tile)
    private int shelfIndex;

    // Moving apps on the shelf (as on Apple TV): hold OK on a tile, then ← → move it, OK drops it, Back cancels. The
    // lifted tile wiggles; the others slide to their new places (each slot's x offset is a spring that returns to 0).
    private static final long HOLD_MS = 500, WIGGLE_MS = 300;
    private static final float LIFT_GROW = 0.08f, WIGGLE_DEG = 1.5f;
    private boolean reordering, reorderAnim, okHeld, holdArmed;
    private int liftIndex = -1;
    private long reorderAt;
    private float wiggle;
    private Spring[] tileSlide = new Spring[0];
    private final Spring moveLift = new Spring(0.3f, 0.72f, 0);
    private List<HomeApps.Item> reorderOrigin;
    private final Runnable holdStart = () -> { if (this.okDown && this.holdArmed) startReorder(); };

    /** Movie: left alone, the deck deals the next film every 15 s (back to the first after the last). */
    private static final long DECK_IDLE_MS = 15_000;
    private final Runnable deckNext = new Runnable() {
        @Override public void run() {
            if (!running) return;
            if (picksOn() && cards.size() > 1 && !drawerOpen && !sheetOpen && !reordering && (cameraPopup == null || !cameraPopup.isShowing())) {
                if (cardIndex + 1 >= cards.size()) {
                    cardIndex = 0;
                    deckTab = -1;   // a fresh deal, not every card sweeping back
                } else {
                    cardIndex++;
                }
                retarget(false);
                wake();
            }
            handler.postDelayed(this, DECK_IDLE_MS);
        }
    };

    private void deckIdleAgain() {
        handler.removeCallbacks(deckNext);
        if (running) handler.postDelayed(deckNext, DECK_IDLE_MS);
    }

    // Corner capsule
    private List<HomeApps.Item> statusItems = new ArrayList<>();
    private Spring[] statusFocus = new Spring[0];
    private RectF[] statusRects = new RectF[0];
    private final RectF capsuleRect = new RectF();
    private float capsuleInfoW;
    private int statusIndex;

    // Hero and background
    private List<Recs.Pick> picks = new ArrayList<>();
    private int pickIndex, heroSlide = 1;
    private Hero hero, heroFrom;
    private long heroFadeAt, bgFadeAt;
    private final Spring heroFocus = new Spring(0.28f, 0.85f, 0);
    private final RectF heroButton = new RectF();
    private Backdrop bgFrom, bgTo;     // null = gradient (no photo)
    private final int[] frostMix = new int[Backdrop.FW * Backdrop.FH];

    // Bottom drawer
    private List<HomeApps.Item> drawerItems = new ArrayList<>();
    private int drawerInputs;          // how many leading items are inputs (the rest are shortcuts)
    private Spring[] drawerFocus = new Spring[0];
    private RectF[] drawerRects = new RectF[0];
    private final RectF weatherCard = new RectF(), quotesCard = new RectF(), prayerCard = new RectF();
    // Prayer times (Prefs.prayerTimes()): today's five and the next one, worked out again each minute.
    private long[] prayerToday;
    private long prayerNextAt, prayerMinute = -1;
    private int prayerNext = -1, prayerNextIndex;
    private String prayerLine = "", prayerCountdown = "";
    private final String[] prayerTimeText = new String[5];
    private final Spring drawer = new Spring(0.46f, 0.92f, 0);
    private boolean drawerOpen;
    private int drawerIndex;

    // "All Apps" sheet
    private List<HomeApps.Item> others = new ArrayList<>();
    private Spring[] gridFocus = new Spring[0];
    private String[] gridLabels;
    private final Spring sheet = new Spring(0.38f, 0.9f, 0);
    private final Spring scroll = new Spring(0.34f, 1f, 0);
    private final RectF focusedCell = new RectF();
    private boolean sheetOpen;
    private int gridIndex;

    // Toasts
    private final ArrayDeque<String> toasts = new ArrayDeque<>();
    private StaticLayout toast;
    private long toastAt;

    // Frames
    private boolean running, tilesDirty, statusDirty, heroDirty, drawerDirty, gridDirty, motionDirty = true;
    private boolean drawerWasMoving, idle;
    private long lastNanos, resumedAt, lastStep;
    private int w, h;
    private float k = 1;
    private String clockText = "", dateText = "", weatherLine = "", amPmText = "";
    // The greeting line, split around the waving hand: "Good Evening, Faizal" 👋 "  ·  Friday, October 23"
    private String greetText = "", dateRest = "";
    private float greetW = -1, waveW, restW;
    private long waveAt = -1;   // uptime when the hand last started waving

    // The clock layout as liquid-glass cards (like the shelf): a pill with the city and the greeting, then the time,
    // the weather and the date. Laid out when their text changes (cardsLayout), drawn in the hero layer.
    private final RectF cPill = new RectF(), cTime = new RectF(), cWx = new RectF(), cDate = new RectF();
    private final FlipClock flip = new FlipClock();
    private final RectF cStrip = new RectF();   // under the flip clock: the city and the next prayer
    private String cCityText = "";
    private boolean cFlip;
    private Paint pPill, pTime, pTemp, pCond, pSoft, pNum, pDay;
    private String cPillText = "", cTempText = "", cCondText = "", cHlText = "", cNumText = "", cDayText = "", cNoteText = "", cSymbol = "";
    private float cU, cPillTextX, cPillBase, cWaveX, cTimeX, cTimeBase, cWxX, cTempBase, cCondBase, cHlBase, cSymX, cSymY, cSymSize,
            cStripBase, cDateX, cNumBase, cDayBase, cNoteBase, cNoteSym, cWxPin;
    private final Paint frostVeil = new Paint(Paint.ANTI_ALIAS_FLAG), frostRim = new Paint(Paint.ANTI_ALIAS_FLAG),
            frostSheen = new Paint(Paint.ANTI_ALIAS_FLAG), chipRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private LinearGradient sheenShader, rimShader;
    private final Matrix rimMatrix = new Matrix();
    private final float[] lightAt = new float[2];
    private RadialGradient glowShader;
    private final Matrix glowMatrix = new Matrix();
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix sheenMatrix = new Matrix();
    // Transparent glass by day (GlassTone): each group of panels has dark or white text, for what the scene shows behind it.
    // Static: a new home screen (a setting changed) starts with what the last one found.
    private static final int G_NONE = -1, G_CLOCK = 0, G_RATES = 1, G_BUTTONS = 2, G_SHELF = 3, G_DRAWER = 4;
    private static final GlassTone glassTone = new GlassTone();
    private static final boolean[] whiteInk = new boolean[5];
    private static final float[] groupInk = new float[5];   // 0 = dark text, 1 = white (the shelf has none: always 0)
    private int group = G_NONE;     // the group being drawn
    private final Paint tileEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap toneImage;
    private long toneAt = -1;
    private int toneFor;
    private boolean toneFailed;
    private final RectF toneRect = new RectF();
    private static boolean flatWhite;
    private boolean skyVeilOff;    // reading the scene (GlassTone): without the drawer's veil
    // What the layout was made for (compared by reference: these strings are only replaced when they change)
    private float cK = -1;
    private int cPrefs = -1;
    private long cWeatherAt = -1, cPrayerMinute = -1;
    private String cLang, cClock, cGreet;
    private Paint lAmPm;
    private long weatherLineAt = -1;
    private int weatherLinePrefs = -1;
    private String weatherLineLanguage = "";
    private long clockMinute = -1;
    private boolean okDown, backDown;

    private Paint labelPaint, metaPaint, clockPaint, buttonPaint, capsuleText, tipPaint, quotePaint, staleQuote;
    private Paint rowTitle, drawerLabel, cardTitle, cardText, cardDim, cardDimRight, bigTemp, hourPaint, hourTemp;
    private Paint pricePaint, changePaint, sheetTitle;
    private TextPaint titlePaint, gridLabel, toastPaint;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowSoft = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowDeep = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shadows shadows = new Shadows();
    private final Map<Bitmap, BitmapShader> imageShaders = new WeakHashMap<>();
    private final Matrix imageMatrix = new Matrix();
    private final Paint imageFill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint veil = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tileFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF tmp = new RectF(), cell = new RectF(), screen = new RectF();
    private final TextPaint fitPaint = new TextPaint();
    private final RectF gridCell = new RectF();
    private LinearGradient[] tileShaders = new LinearGradient[0];
    private LinearGradient tileGlow, cardSheen;
    private float tileShaderH, cardSheenH;
    private LinearGradient[] lightSheens = new LinearGradient[0], lightRims = new LinearGradient[0];
    private float[] lightShaderW = new float[0];
    private android.graphics.ColorFilter veilFilter;
    private float veilAmount = -1;
    private int veilColor;
    private HomeData.Weather textWeather;
    private long textPricesAt = -1, textMinute = -1;
    private int textPrefs = -1;
    private String textLanguage;
    private String weatherTitle, nowTemp, highLow, sunriseText, sunsetText, staleText;
    private final String[] hourText = new String[6], hourTempText = new String[6];
    private final String[] priceText = new String[HomeData.COINS.length], changeText = new String[HomeData.COINS.length];

    /** What the hero shows: a recommendation or, without any, the date, the time and the weather. */
    private static final class Hero {
        String label = "", title = "", meta = "";
        boolean clock, button;
        int dots, dot;
        StaticLayout titleLayout;

        boolean sameText(Hero o) {
            return o != null && clock == o.clock && label.equals(o.label) && title.equals(o.title) && meta.equals(o.meta);
        }
    }

    /** One layer of the screen. It draws in full-screen coordinates: the glass needs each pixel's real position. */
    private final class Layer extends View {
        private final int kind;

        Layer(Context c, int kind) {
            super(c);
            this.kind = kind;
        }

        @Override protected void onDraw(Canvas c) {
            if (labelPaint == null) return;
            c.translate(-getLeft(), -getTop());
            // The layer may be shifted (bottom drawer): the glass reads the background from where it really is. The
            // drawer and the top buttons are always drawn as if resting in place (they are only visible there and are
            // not redrawn while they move).
            scene.setOffset(0, kind == DRAWER || kind == STATUS ? 0 : getTranslationY());
            switch (kind) {
                case SKY: drawSky(c); break;
                case HERO: drawLightTop(c); break;
                case STATUS: drawLightButtons(c); break;
                case PLATTER: drawPlatter(c); break;
                case WET: drawShelfRain(c); break;
                case TILES: drawTiles(c); break;
                case DRAWER: drawDrawer(c); break;
                case SHEET: drawSheet(c); break;
                default: drawToast(c); break;
            }
            scene.setOffset(0, 0);
        }
    }

    private final Runnable reloadSoon = this::reload;

    private final TvInputManager.TvInputCallback inputCallback = new TvInputManager.TvInputCallback() {
        @Override public void onInputStateChanged(String inputId, int state) { reloadSoon(); }
        @Override public void onInputAdded(String inputId) { reloadSoon(); }
        @Override public void onInputRemoved(String inputId) { reloadSoon(); }
    };

    private void reloadSoon() {
        handler.removeCallbacks(reloadSoon);
        handler.postDelayed(reloadSoon, 500);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            wake();
            data.refreshIfStale();
            recs.refreshIfStale();
            checkNotices();
            updatePalette();
            checkNight(true);
            refreshCameraStill();
            if (skyOn() && inkOn()) {
                // The ink wallpaper's colors follow the time of day: the glass follows them, and a still wallpaper
                // (motion off) is redrawn for them too.
                if (inkSky.glassColor(skyCode(), inkHour()) != inkGlass) neutralGlass();
                if (!Prefs.wallpaperMotion()) sky.invalidate();
            }
            updatePicks();      // three new ones every hour
            handler.postDelayed(this, 15_000);
        }
    };

    HomeView(Activity a) {
        super(a);
        activity = a;
        data = HomeData.get(a);
        recs = Recs.get(a);
        click = new Click(a);
        ui = a.getSharedPreferences("home-ui", Context.MODE_PRIVATE);
        tvInputs = (TvInputManager) a.getSystemService(Context.TV_INPUT_SERVICE);
        setFocusable(true);
        sky = new Layer(a, SKY);
        heroLayer = new Layer(a, HERO);
        status = new Layer(a, STATUS);
        platter = new Layer(a, PLATTER);
        wet = new Layer(a, WET);   // redrawn all the time while it rains: never a GPU layer of its own
        tiles = new Layer(a, TILES);
        drawerLayer = new Layer(a, DRAWER);
        sheetLayer = new Layer(a, SHEET);
        toastLayer = new Layer(a, TOAST);
        inkSky.onArt = () -> post(() -> {   // the terraces or the forest have loaded
            skyLayerOn = false;
            sky.invalidate();
            platter.invalidate();
            wet.invalidate();
            status.invalidate();
            heroLayer.invalidate();
        });
        // Hardware layers on the GPU: only the one that changed is redrawn; moving, fading and scaling stay cheap.
        // Not on Android 9 to 11: on older GPUs (a Mi Box 3's Mali-450) redrawing and compositing a big layer on every
        // frame cost more than drawing straight to the screen (measured: focus on the picks 33 → 12 ms a frame, the
        // drawer 19 → 17 ms).
        for (View v : new View[] {heroLayer, status, platter, tiles, drawerLayer, sheetLayer}) v.setLayerType(Ui.LEGACY ? LAYER_TYPE_NONE : LAYER_TYPE_HARDWARE, null);
        for (View v : new View[] {sky, heroLayer, status, platter, wet, tiles, drawerLayer, sheetLayer, toastLayer}) {
            v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);   // TalkBack reads the items (Spoken)
            addView(v);
        }
        setContentDescription("Weatherglass TV");
        drawerLayer.setVisibility(INVISIBLE);
        for (int i = 0; i < 7; i++) {
            topFocus[i] = new Spring(0.26f, 0.85f, 0);
            topRects[i] = new RectF();
        }
        for (int i = 0; i < ROW_MAX; i++) {
            cardFocus[i] = new Spring(0.3f, 0.86f, 0);
            cardRects[i] = new RectF();
        }
        makeLightButtons();
        recs.setLight(true);
        checkNight(false);
        sheetLayer.setVisibility(INVISIBLE);
        scene.setMotion(0.6f, 0f);
        updatePalette();
        // First time: right away (a cold start opens with the apps already there); missing logos come from reload().
        setShelf(HomeApps.shelf(a, false));
        setStatusItems(statusList(a));
        setDrawerItems(drawerList(a));
    }

    // MARK: - Lifecycle (called by HomeActivity)

    private boolean behind;   // the settings drawer is opening over us: keep drawing, the wallpaper stays alive behind it

    // Behind the drawer, except on its Theme page, nothing moves, so the drawer has the GPU to itself: from this moment on
    // (0: moving), late enough for a scene that has just changed or loaded to finish fading in.
    private long stillAt;

    void setStill(boolean on) {
        stillAt = on ? SystemClock.uptimeMillis() + 4000 : 0;
        wake();
    }

    /** Leaving the front: true if it's only for the settings drawer. */
    boolean staysBehind() {
        if (!behind) return false;
        behind = false;
        stillAt = Math.max(SystemClock.uptimeMillis(), resumedAt + 5000);
        cancelReorder(true);
        handler.removeCallbacks(holdStart);
        okHeld = holdArmed = false;
        return true;
    }

    /** Alive behind the settings drawer, without the hello. */
    void resumeBehind() {
        boolean was = running;
        resume();   // moving again
        if (!was) waveAt = -1;
    }

    /** Another look from Settings > Theme, while the drawer is still open: everything that depends on it, in place. */
    void restyle() {
        if (!running || w == 0) return;
        checkLastLook();
        if (!inkOn()) inkSky.release();   // the scene's images: Movie and Lite don't need them
        clockMinute = -1;
        updateClock();
        layoutShelf();
        layoutStatus();
        layoutDrawer();
        layoutLight();
        hero = null;
        heroFrom = null;
        recs.refreshIfStale();
        updatePalette();
        updatePicks();
        showLook();
        statusDirty = heroDirty = drawerDirty = tilesDirty = motionDirty = true;
        checkNight(true);
        invalidateAll();
        wake();
    }

    /** The background follows the Wallpaper setting (the sky, or the pick's photo again). */
    private void showLook() {
        if (skyOn() || liteOn()) {
            if (bgTo != null) showBackdrop(null);
            skyNight = skyIsNight() ? 1 : 0;   // a Sky preview picked in Settings shows straight away
            neutralGlass();
        } else if (!picksOn()) {
            Recs.Pick pick = currentPick();
            Backdrop b = pick == null ? null : recs.backdrop(pick);
            if (b != null) showBackdrop(b);
        }
    }

    void resume() {
        behind = false;
        setStill(false);
        if (running) {   // it stayed alive behind the settings
            if (sheetOpen) closeSheet();
            return;
        }
        running = true;
        handler.removeCallbacks(letGo);
        checkNight(false);
        resumedAt = SystemClock.uptimeMillis();
        checkLastLook();
        lastNanos = 0;
        lastStep = 0;
        data.addListener(this);
        recs.addListener(this);
        data.refreshIfStale();
        recs.refreshIfStale();
        if (tvInputs != null) tvInputs.registerCallback(inputCallback, handler);
        handler.postDelayed(tick, 15_000);
        deckIdleAgain();
        checkNotices();
        clockMinute = -1;   // the greeting again (its name may have changed in Settings)
        waveAt = SystemClock.uptimeMillis() + 300;   // a wave hello, once, as the home screen appears
        reload();
        updatePalette();
        updatePicks();
        showLook();
        checkNight(false);
        refreshCameraStill();
        if (sheetOpen) closeSheet();
        sheet.snap(sheet.target);
        motionDirty = true;
        invalidateAll();
        idle = false;
        Choreographer.getInstance().postFrameCallback(this);
        spoken.readAgain();
    }

    void pause() {
        if (!running) return;
        running = false;
        if (cameraPopup != null) cameraPopup.dismiss();
        cancelReorder(true);
        handler.removeCallbacks(holdStart);
        okHeld = holdArmed = false;
        Choreographer.getInstance().removeFrameCallback(this);
        handler.removeCallbacks(letGo);
        handler.postDelayed(letGo, 400);   // not while the next screen is opening
        handler.removeCallbacks(tick);
        handler.removeCallbacks(reloadSoon);
        handler.removeCallbacks(deckNext);
        data.removeListener(this);
        recs.removeListener(this);
        if (tvInputs != null) tvInputs.unregisterCallback(inputCallback);
    }

    /** Away: the scene's images leave the memory (the screensaver loads its own), and a still of it stays for the way back. */
    private void letSkyGo() {
        if (running) return;
        if (!inkOn()) lastLook.drop();
        else if (inkSky.ready()) {
            lastLook.take(inkSky, Math.round(w * skyScale), Math.round(h * skyScale), skyCode(), inkHour(), SystemClock.uptimeMillis(),
                    skyParallax, Prefs.wallpaperMotion());
        }
        inkSky.release();
        skyLayer.release();
        skyLayerOn = false;
    }

    /** The TV is short of memory while we're away. */
    void trim() {
        if (!running) lastLook.drop();
    }

    void destroy() {
        pause();
        handler.removeCallbacks(letGo);
        inkSky.release();
        skyLayer.release();
        lastLook.drop();
        click.release();
    }

    /** The weather sky is the background (any Wallpaper setting but the picks' photos). */
    private boolean skyOn() {
        return !Prefs.wallpaper().equals("photos") && !Prefs.lite();
    }

    /** The weather the sky shows: the real one, or the one picked in Settings (Sky preview). */
    private int skyCode() {
        int code = Prefs.skyWeatherCode();
        return code == Integer.MIN_VALUE ? data.weather.code : code;
    }

    /** The camera live in a popup; OK there opens it full screen in VLC, and its last frame becomes the tile. */
    private void openCameraPopup(HomeApps.Item it) {
        if (cameraPopup != null && cameraPopup.isShowing()) return;
        HomeApps.Item item = it;
        cameraPopup = new CameraPopup(activity, it.uri,
                () -> {
                    if (!HomeApps.openCamera(activity, item)) showToast(Ui.tr("Instale o VLC para ver a câmera.", "Install VLC to watch the camera."));
                },
                frame -> {
                    if (cameraThumb == null || camera == null) return;
                    camera.tile = cameraThumb.keep(frame);
                    frame.recycle();
                    tiles.invalidate();
                });
        cameraPopup.show();
    }

    /** A new still for the camera tile (CameraThumb asks the camera at most every 5 minutes). */
    private void refreshCameraStill() {
        if (cameraThumb == null || !running) return;
        cameraThumb.refresh(b -> {
            if (camera == null) return;
            camera.tile = b;
            tiles.invalidate();
        });
    }

    /** A live scene, the ink mountains, the rice terraces or the pine forest, is the background (Theme setting). */
    private boolean inkOn() {
        return Prefs.liveScene();
    }

    /**
     * The hour for the ink wallpaper: the one picked in Settings (Sky preview), or the real time mapped onto its day
     * with today's real sunrise and sunset in your city.
     */
    private float inkHour() {
        float picked = Prefs.skyTimeHour();
        if (picked >= 0) return picked;
        float hour = Shaders.timeOfDay(System.currentTimeMillis(), 0) / 3_600_000f;
        float rise = Shaders.timeOfDay(data.weather.sunrise, (long) (InkSky.SUNRISE * 3_600_000L)) / 3_600_000f;
        float set = Shaders.timeOfDay(data.weather.sunset, (long) (InkSky.SUNSET * 3_600_000L)) / 3_600_000f;
        return InkSky.canonical(hour, rise, set);
    }

    /** Night for the sky (and the text over it): the real time, or the time picked in Settings (Sky preview). */
    private boolean skyIsNight() {
        // Light or Dark picked in Settings wins over the hour, the Sky preview's too
        if (!skyOn() || !Prefs.theme().equals("auto")) return data.isNight(System.currentTimeMillis());
        float picked = Prefs.skyTimeHour();
        if (picked >= 0) return InkSky.night(picked) >= 0.5f;
        if (inkOn()) return InkSky.night(inkHour()) >= 0.5f;   // dusk turns the text white
        return data.isNight(System.currentTimeMillis());
    }

    /** Starting state (Home pressed while the home screen is showing): first app focused, drawer and sheet closed. */
    void reset(boolean animated) {
        wake();
        cancelReorder(!animated);
        zone = Z_SHELF;
        shelfIndex = 0;
        sheetOpen = false;
        drawerOpen = false;
        if (animated) {
            sheet.target = 0;
            drawer.target = 0;
        } else {
            sheet.snap(0);
            drawer.snap(0);
        }
        if (pickIndex != 0 && !picks.isEmpty()) {
            pickIndex = 0;
            updatePicks();
        }
        if (tab != 0) selectTab(0);
        cardIndex = 0;   // For You starts again from its first film
        retarget(!animated);
        motionDirty = true;
    }

    /** The three corner buttons, with their names in the current language. */
    private void makeLightButtons() {
        lightButtons.clear();
        lightButtons.add(HomeApps.action(HomeApps.LIVE_TV, "live", Ui.tr("TV aberta", "Live TV"), "live_tv"));
        lightButtons.add(HomeApps.action(HomeApps.INPUTS, "inputs", Ui.tr("Entradas HDMI", "HDMI Inputs"), "hdmi"));
        lightButtons.add(HomeApps.action(HomeApps.SETTINGS, "settings", Ui.tr("Configurações", "Settings"), "settings"));
    }

    private static String[] tabs() {
        return Recs.listNames();
    }

    @Override public void onData() {
        wake();
        updatePalette();
        checkNight(true);
        if (skyOn() && bgTo == null && bgFadeAt == 0) {
            neutralGlass();
            sky.invalidate();
            platter.invalidate();
        }
        layoutStatus();
        heroDirty = statusDirty = drawerDirty = true;
        platter.invalidate();
    }

    @Override public void onRecs() {
        wake();
        updatePicks();
    }

    private void invalidateAll() {
        for (View v : new View[] {sky, heroLayer, status, platter, wet, tiles, drawerLayer}) v.invalidate();
    }

    // MARK: - Size and layers

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        float kk = width / 1920f;
        measure(sky, width, height);
        measure(heroLayer, width, Math.round(790 * kk));
        measure(status, Math.round(1160 * kk), Math.round(240 * kk));
        // Sized to what they draw (the glass and its shadow; the grown tiles and their shadows): smaller layers are
        // cheaper for the GPU to composite on every frame of the drawer animation.
        measure(platter, width, Math.round(320 * kk));
        measure(wet, width, height - Math.round(480 * kk));
        measure(tiles, width, Math.round(270 * kk));
        measure(drawerLayer, width, Math.round(600 * kk));
        measure(sheetLayer, width, height);
        measure(toastLayer, Math.round(1000 * kk), Math.round(220 * kk));
        setMeasuredDimension(width, height);
    }

    private static void measure(View v, int width, int height) {
        v.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l, height = b - t;
        float kk = width / 1920f;
        sky.layout(0, 0, width, height);
        place(heroLayer, 0, 0);
        place(status, width - status.getMeasuredWidth(), 0);
        place(platter, 0, Math.round(750 * kk));
        place(wet, 0, Math.round(480 * kk));
        place(tiles, 0, Math.round(790 * kk));
        place(drawerLayer, 0, Math.round(470 * kk));
        sheetLayer.layout(0, 0, width, height);
        sheetLayer.setPivotX(width / 2f);
        sheetLayer.setPivotY(height / 2f);
        place(toastLayer, (width - toastLayer.getMeasuredWidth()) / 2, 0);
    }

    private static void place(View v, int x, int y) {
        v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        w = width;
        h = height;
        k = w / 1920f;
        screen.set(0, 0, w, h);
        scene.setSize(w, h);
        skyLayerOn = false;
        skyScale = Ui.LEGACY && android.os.Build.VERSION.SDK_INT >= 29 && w > 1280 ? 1280f / w : 1;
        weatherSky.setSize(Math.round(w * skyScale), Math.round(h * skyScale));
        inkSky.setSize(Math.round(w * skyScale), Math.round(h * skyScale));
        makePaints();
        gridLabels = null;
        clockMinute = -1;
        updateClock();
        layoutShelf();
        layoutStatus();
        layoutDrawer();
        layoutLight();
        hero = null;
        heroFrom = null;
        updatePicks();
        motionDirty = true;
        wake();
    }

    private void makePaints() {
        labelPaint = Ui.text(Ui.medium, 25 * k, 0xC7FFFFFF);
        labelPaint.setLetterSpacing(0.1f);
        titlePaint = new TextPaint(Ui.text(Ui.displayMedium, 76 * k, 0xFFFFFFFF));
        titlePaint.setLetterSpacing(0.005f);
        metaPaint = Ui.text(Ui.medium, 29 * k, 0xD1FFFFFF);
        metaPaint.setLetterSpacing(0.014f);
        clockPaint = Ui.numbers(Ui.thin, 176 * k, 0xFFFFFFFF);
        clockPaint.setLetterSpacing(-0.01f);
        for (Paint p : new Paint[] {labelPaint, titlePaint, metaPaint, clockPaint}) p.setShadowLayer(22 * k, 0, 2 * k, 0x59000000);
        lTitle = Ui.text(Ui.displaySemibold, 76 * k, L_INK);
        lTitle.setLetterSpacing(0.004f);
        lTab = Ui.text(Ui.medium, 30 * k, L_DIM);
        lTabOn = Ui.text(Ui.semibold, 30 * k, L_INK);
        lCardTitle = Ui.text(Ui.semibold, 31 * k, L_INK);
        lCardTitle.setLetterSpacing(0.012f);
        lCardMeta = Ui.text(Ui.medium, 25 * k, L_DIM);
        lQuote = Ui.numbers(Ui.regular, 21 * k, L_FAINT);
        lTip = Ui.text(Ui.semibold, 25 * k, L_INK);
        lTip.setTextAlign(Paint.Align.CENTER);
        lDate = Ui.text(Ui.semibold, 28 * k, L_DIM);   // the size of the rates
        lWave = Ui.text(Ui.medium, 30 * k, 0xFFFFFFFF);
        lClock = Ui.numbers(Ui.light, 200 * k, L_INK);
        lClock.setLetterSpacing(-0.01f);
        lWeather = Ui.text(Ui.medium, 34 * k, L_DIM);
        lClockQuote = Ui.numbers(Ui.medium, 28 * k, L_DIM);
        lAmPm = Ui.text(Ui.medium, 56 * k, L_INK);
        makeForYouPaints();
        makeLitePaints();
        lightGradient = null;
        buttonPaint = Ui.text(Ui.semibold, 29 * k, INK);
        capsuleText = Ui.numbers(Ui.medium, 29 * k, 0xF2FFFFFF);
        tipPaint = Ui.text(Ui.semibold, 25 * k, 0xF2FFFFFF);
        tipPaint.setTextAlign(Paint.Align.CENTER);
        tipPaint.setShadowLayer(16 * k, 0, 1 * k, 0x99000000);
        // Quotes: a subtle detail, smaller and dimmer than the rest.
        quotePaint = Ui.numbers(Ui.regular, 21 * k, 0xB8FFFFFF);
        quotePaint.setShadowLayer(14 * k, 0, 1 * k, 0x99000000);
        staleQuote = Ui.text(Ui.medium, 21 * k, 0x99FFFFFF);
        staleQuote.setTextAlign(Paint.Align.RIGHT);
        rowTitle = Ui.text(Ui.semibold, 25 * k, 0xB3FFFFFF);
        drawerLabel = Ui.text(Ui.medium, 23 * k, 0xEBFFFFFF);
        drawerLabel.setTextAlign(Paint.Align.CENTER);
        cardTitle = Ui.text(Ui.semibold, 25 * k, 0xB3FFFFFF);
        cardText = Ui.text(Ui.medium, 29 * k, 0xF2FFFFFF);
        cardDim = Ui.numbers(Ui.medium, 23 * k, 0xADFFFFFF);
        cardDimRight = Ui.text(Ui.medium, 21 * k, 0x99FFFFFF);
        cardDimRight.setTextAlign(Paint.Align.RIGHT);
        bigTemp = Ui.numbers(Ui.light, 100 * k, 0xFFFFFFFF);
        hourPaint = Ui.numbers(Ui.medium, 22 * k, 0xADFFFFFF);
        hourPaint.setTextAlign(Paint.Align.CENTER);
        hourTemp = Ui.numbers(Ui.medium, 26 * k, 0xF2FFFFFF);
        hourTemp.setTextAlign(Paint.Align.CENTER);
        pricePaint = Ui.numbers(Ui.medium, 26 * k, 0xF2FFFFFF);
        pricePaint.setTextAlign(Paint.Align.RIGHT);
        changePaint = Ui.numbers(Ui.semibold, 21 * k, 0xFFFFFFFF);
        changePaint.setTextAlign(Paint.Align.CENTER);
        sheetTitle = Ui.text(Ui.displaySemibold, 40 * k, 0xFFFFFFFF);
        sheetTitle.setTextAlign(Paint.Align.CENTER);
        gridLabel = new TextPaint(Ui.text(Ui.medium, 24 * k, 0x99FFFFFF));
        gridLabel.setTextAlign(Paint.Align.CENTER);
        toastPaint = new TextPaint(Ui.text(Ui.medium, 26 * k, 0xF2FFFFFF));
        shadow.setMaskFilter(new BlurMaskFilter(SHADOW_BLUR * k, BlurMaskFilter.Blur.NORMAL));
        shadowSoft.setMaskFilter(new BlurMaskFilter(12 * k, BlurMaskFilter.Blur.NORMAL));
        shadowDeep.setMaskFilter(new BlurMaskFilter(DEEP_BLUR * k, BlurMaskFilter.Blur.NORMAL));
        halo.setMaskFilter(new BlurMaskFilter(22 * k, BlurMaskFilter.Blur.NORMAL));
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(2 * k);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(2.5f * k);
    }

    // MARK: - Frames: 60 per second while something moves; nothing is redrawn when still

    @Override public void doFrame(long frameTimeNanos) {
        if (!running) return;
        float dt = lastNanos == 0 ? 1 / 60f : Math.min(0.05f, (frameTimeNanos - lastNanos) / 1e9f);
        lastNanos = frameTimeNanos;
        long up = SystemClock.uptimeMillis();

        boolean tilesMoving = false, growing = false;
        for (Spring f : tileFocus) {
            boolean moves = f.step(dt);
            // The end of the spring moves an icon by less than a tenth of a pixel, and redraws them all for it: skipped
            if (moves && Math.abs(f.value - f.target) < 0.005f && Math.abs(f.velocity) < 0.1f) f.snap(f.target);
            tilesMoving |= moves;
            growing |= Math.abs(f.value - f.target) > 0.02f;
        }
        if (reorderAnim) tilesMoving |= stepReorder(dt, up);
        boolean statusMoving = step(statusFocus, dt);
        boolean heroMoving = heroFocus.step(dt);
        boolean topMoving = step(topFocus, dt), cardsMoving = step(cardFocus, dt);
        cardsMoving |= catSlide.step(dt) | catSlideW.step(dt);
        if (topMoving) status.invalidate();
        heroMoving |= topMoving | cardsMoving;
        boolean drawerItemsMoving = step(drawerFocus, dt);
        boolean gridMoving = step(gridFocus, dt) | scroll.step(dt);
        boolean drawerMoving = drawer.step(dt);
        boolean sheetMoving = sheet.step(dt);
        boolean toastFading = tickToast(up);
        boolean heroFading = tickHeroFade(up);
        boolean bgFading = tickBackgroundFade(up);
        boolean nightMoving = tickNight(up);

        boolean skyBusy = false;
        long skyWait = -1;   // only the sky drifting: ms until its next frame (the loop sleeps until then)
        if (skyOn()) {
            // Parallax: the sky slides the other way as the focus moves along the shelf, and eases into place.
            if (zone == Z_SHELF && shelf.size() > 1) skyParallaxTarget = shelfIndex / (float) (shelf.size() - 1) * 2 - 1;
            float diff = skyParallaxTarget - skyParallax;
            boolean sliding = Math.abs(diff) > SLIDE_END;
            skyParallax = sliding ? skyParallax + diff * Math.min(1, dt * 2.5f) : skyParallaxTarget;
            // Sunset and sunrise: the sky fades between its day and night colors over ~3 s.
            float nightTo = skyIsNight() ? 1 : 0;
            if (skyNight < 0) skyNight = nightTo;
            if (skyNight != nightTo) {
                skyNight = nightTo > skyNight ? Math.min(nightTo, skyNight + dt / 3) : Math.max(nightTo, skyNight - dt / 3);
                sliding = true;
                if (skyNight == nightTo) neutralGlass();
            }
            // The sky's own motion, at 20 frames a second (enough for clouds and rain, light on older TVs); not
            // under the All Apps sheet.
            boolean animating = Prefs.wallpaperMotion() && (stillAt == 0 || up < stillAt) && sheet.value < 0.5f || lastLook.on();
            long frame = lastLook.on() ? 33 : inkOn() ? InkSky.frameMs(WeatherSky.kind(skyCode())) : 50;
            skyReuse = true;
            // While the icons grow and shrink too, the scene takes every third frame, so the ones between stay light
            long slide = growing ? 45 : 28;
            if (growing && skyScale < 1 && sliding) frame = Math.max(frame, slide);
            if (sliding && (skyScale == 1 || up - skyDrawnAt >= slide) || skyOwed && !sliding || animating && up - skyDrawnAt >= frame) {
                sky.invalidate();
                skyDrawnAt = up;
                skyOwed = skyReuse = false;
            } else if (sliding) {
                skyOwed = true;
            }
            boolean aside = tilesMoving || Math.abs(diff) > 0.05f;
            wetFlying = Ui.clamp(wetFlying + dt * (aside ? -7 : 1.5f));
            // The rain on the shelf keeps the scene's pace, even while the scene slides faster; at rest once the scene is
            int wetTo = !inkOn() || inkSky.rain.shown <= 0 || shelf.isEmpty() ? 0 : animating ? 2 : 1;
            // (in the scene's own frames where it has a layer: never a frame more just for the drops)
            boolean wetDue = skyScale == 1 || !sliding ? up - wetAt >= 28 : skyDrawnAt == up;
            if (wetTo != wetNow || wetTo == 2 && wetDue) {
                wet.invalidate();
                wetNow = wetTo;
                wetAt = up;
            }
            // Sliding or fading needs every frame; a drift alone needs one every 83 ms (50 for rain, 33 for a flag): no need to wake
            // up 60 times a second for it.
            skyBusy = sliding;
            if (!sliding && animating) skyWait = Math.max(1, frame - (up - skyDrawnAt));
        }
        // For You: the artwork crossfades, then breathes at 20 frames a second (it drifts a few pixels a second); the
        // film's text rises in and the row slides in at full speed
        boolean rising = false;
        if (picksOn()) {
            boolean fading = artFadeAt != 0;
            if (fading && up - artFadeAt >= ART_FADE_MS) {
                artFadeAt = 0;
                artFrom = null;
                fading = false;
                sky.invalidate();
                heroLayer.invalidate();
                platter.invalidate();
                status.invalidate();
            }
            boolean breathing = artTo != null && Prefs.wallpaperMotion() && (stillAt == 0 || up < stillAt) && sheet.value < 0.5f;
            if (fading || breathing && up - skyDrawnAt >= 50) {
                sky.invalidate();
                skyDrawnAt = up;
            }
            skyBusy = fading;
            if (!fading && breathing) skyWait = Math.max(1, 50 - (up - skyDrawnAt));
            rising = deckAt != 0 && up - deckAt < DECK_MS + 50;
            if (rising) heroLayer.invalidate();
        }
        if (drawerMoving || sheetMoving || motionDirty) updateMotion();
        // Opening and closing the drawer only moves the cached layers: redrawing the glass on every frame made the TV
        // drop frames (measured: ~50 ms of GPU per frame). The app tiles have no glass; the top buttons fade out as
        // they rise; the drawer is drawn resting in place; the glass shelf is redrawn once the drawer stops, so the
        // glass shows the background where it ended up.
        if (tilesMoving || tilesDirty) tiles.invalidate();
        if (statusMoving || statusDirty || bgFading) status.invalidate();
        if (heroMoving || heroDirty || heroFading) heroLayer.invalidate();
        if (drawerItemsMoving || drawerDirty || bgFading) drawerLayer.invalidate();
        if (gridMoving || gridDirty) sheetLayer.invalidate();
        if (drawerMoving || bgFading) sky.invalidate();
        else skyReuse = false;
        if (bgFading || (drawerWasMoving && !drawerMoving)) platter.invalidate();
        drawerWasMoving = drawerMoving;
        tilesDirty = statusDirty = heroDirty = drawerDirty = gridDirty = motionDirty = false;
        if (updateClock()) {
            layoutStatus();
            status.invalidate();
            if (hero != null && hero.clock) {
                refreshHero(false);
                heroLayer.invalidate();
            }
            if (!picksOn()) heroLayer.invalidate();
        }

        // The hand waving after the greeting (clock layout)
        boolean waving = !picksOn() && waveAt >= 0 && up - waveAt < Ui.WAVE_MS + 100;
        if (liteOn() && waving) heroLayer.invalidate();
        if (waving) heroLayer.invalidate();
        // The flip clock's cards turning, for a moment once a minute
        boolean flipping = skyOn() && Prefs.flipClock() && flip.flipping(up);
        if (flipping) heroLayer.invalidate();
        nightMoving |= tickTone(up, dt, tilesMoving || drawerMoving || sheetMoving || sheet.value > 0.001f);

        // Busy: something is moving, or the sheet or the drawer is open.
        boolean busy = waving || flipping || rising || tilesMoving || statusMoving || heroMoving || drawerItemsMoving || gridMoving || drawerMoving
                || sheetMoving || toastFading || heroFading || bgFading || nightMoving || sheetOpen || sheet.value > 0.001f
                || drawerOpen || drawer.value > 0.001f || toast != null || !toasts.isEmpty() || skyBusy;
        idle = !busy;
        if (busy) Choreographer.getInstance().postFrameCallback(this);
        else Choreographer.getInstance().postFrameCallbackDelayed(this, skyWait >= 0 ? skyWait : 1000);
    }

    private void wake() {
        if (!running || !idle) return;
        idle = false;
        lastNanos = 0;
        Choreographer.getInstance().removeFrameCallback(this);
        Choreographer.getInstance().postFrameCallback(this);
    }

    private static boolean step(Spring[] springs, float dt) {
        boolean moving = false;
        for (Spring s : springs) moving |= s.step(dt);
        return moving;
    }

    /** Drawer and sheet: the layers' positions and opacity (without redrawing their content). */
    private void updateMotion() {
        float d = drawer.value, dc = Ui.clamp(d), s = Ui.clamp(sheet.value);
        float home = 1 - s, top = home * (1 - smoothstep(0, 0.32f, dc));
        float shift = SHIFT * k;
        float lift = -d * shift;
        show(heroLayer, top, lift);
        show(status, top, lift);
        show(platter, home, lift);
        show(wet, home > 0.002f ? 1 : 0, lift);   // it fades itself (drawShelfRain): an alpha here would cost a layer
        if (wetNow != 0) wet.invalidate();
        show(tiles, home, lift);
        float da = home * smoothstep(0.1f, 0.6f, dc);
        drawerLayer.setTranslationY((1 - d) * shift);
        drawerLayer.setAlpha(da);
        drawerLayer.setVisibility(da > 0.002f ? VISIBLE : INVISIBLE);
        sheetLayer.setVisibility(s > 0.001f || sheetOpen ? VISIBLE : INVISIBLE);
        sheetLayer.setAlpha(s);
        float scale = 1.04f - 0.04f * s;
        sheetLayer.setScaleX(scale);
        sheetLayer.setScaleY(scale);
    }

    private static void show(View v, float alpha, float translationY) {
        v.setAlpha(alpha);
        v.setTranslationY(translationY);
        v.setVisibility(alpha > 0.002f ? VISIBLE : INVISIBLE);
    }

    private boolean updateClock() {
        long now = System.currentTimeMillis();
        long minute = now / 60_000;
        if (minute == clockMinute || clockPaint == null) return false;
        clockMinute = minute;
        clockText = Ui.clock(now);
        dateText = Ui.greeting(now) + "  ·  " + Ui.date(now);
        greetText = Ui.greeting(now);
        dateRest = "  ·  " + Ui.date(now);
        greetW = -1;
        return true;
    }

    private void updatePalette() {
        HomeData.Weather wx = data.weather;
        Shaders.sky(scene.palette, System.currentTimeMillis(), wx.sunrise, wx.sunset);
        scene.applyPalette();
    }

    // MARK: - Recommendations: hero and background

    private Recs.Pick currentPick() {
        return picks.isEmpty() ? null : picks.get(Math.min(pickIndex, picks.size() - 1));
    }

    /** This hour's picks: the cards and the background image (called when Recs notifies and every 15 s). */
    private void updatePicks() {
        if (labelPaint == null) return;
        updateCards();
    }

    private static boolean samePicks(List<Recs.Pick> a, List<Recs.Pick> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!Recs.key(a.get(i)).equals(Recs.key(b.get(i)))) return false;
        return true;
    }

    /**
     * Rebuilds the hero. With `animate`, a different title slides in while the previous one slides out; details that
     * arrive later (genre, runtime) just appear.
     */
    private void refreshHero(boolean animate) {
        Hero next = makeHero();
        if (next.sameText(hero) && hero.dots == next.dots && hero.dot == next.dot && hero.button == next.button) return;
        boolean other = hero != null && (hero.clock != next.clock || !hero.title.equals(next.title));
        if (animate && other) {
            heroFrom = hero;
            heroFadeAt = SystemClock.uptimeMillis();
        }
        boolean layoutChanged = hero == null || hero.clock != next.clock;
        hero = next;
        heroDirty = true;
        if (layoutChanged) layoutStatus();
    }

    private Hero makeHero() {
        Hero h = new Hero();
        Recs.Pick p = currentPick();
        if (p == null) {
            h.clock = true;
            h.label = Ui.date(System.currentTimeMillis()).toUpperCase(Ui.locale());
            return h;
        }
        h.label = Recs.periodLabel();
        h.title = p.title == null ? "" : p.title;
        h.meta = p.meta == null ? "" : p.meta;
        h.button = p.pkg != null;
        h.dots = picks.size();
        h.dot = pickIndex;
        h.titleLayout = StaticLayout.Builder.obtain(h.title, 0, h.title.length(), titlePaint, Math.max(1, Math.round(HERO_TITLE_W * k)))
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(0, 0.94f)
                .setIncludePad(false)
                .build();
        return h;
    }

    /** ←/→ on the hero: the next (or previous) of this hour's picks. */
    private boolean browse(int dir) {
        if (picks.size() < 2) return false;
        int next = pickIndex;
        for (int i = 0; i < picks.size(); i++) {
            next = (next + dir + picks.size()) % picks.size();
            if (zone != Z_HERO || picks.get(next).pkg != null) break;
        }
        if (next == pickIndex) return false;
        pickIndex = next;
        heroSlide = dir;
        refreshHero(true);
        Backdrop b = recs.backdrop(currentPick());
        if (b != null) showBackdrop(b);
        spoken.focusMoved();
        return true;
    }

    /** Swaps the background with a cross-fade (from one image to another, from the gradient to an image, or back). */
    private void showBackdrop(Backdrop b) {
        if (skyOn()) b = null;   // the weather sky stays behind the picks
        if (b == bgTo) return;
        long up = SystemClock.uptimeMillis();
        // In the middle of another swap, start from whichever is more visible.
        if (bgFadeAt == 0 || fadeEase(bgFadeAt, up) >= 0.5f) bgFrom = bgTo;
        bgTo = b;
        bgFadeAt = up;
        nightPair = false;
        if (b == null || glassOf(b) == null) return;
        if (bgFrom == null || glassOf(bgFrom) == null) {
            scene.setFrost(frostOf(b));
            scene.setGlassImage(glassOf(b));
        } else {
            scene.setGlassImages(glassOf(bgFrom), glassOf(b));
        }
    }

    /** What the glass shows: the photo lightened (by day), darkened (at night) or blended in between. */
    private int[] glassOf(Backdrop b) {
        if (b.nightGlass == null || night <= 0.001f) return b.lightGlass;
        if (night >= 0.999f) return b.nightGlass;
        // During the transition, the blend (only for the current background; a photo fading in uses the nearer side).
        if (b != bgTo) return night < 0.5f ? b.lightGlass : b.nightGlass;
        for (int i = 0; i < glassNight.length; i++) glassNight[i] = mix(b.lightGlass[i], b.nightGlass[i], night);
        return glassNight;
    }

    /** No photo: the glass reads the background's own gray (not Scene's default aurora, which isn't on screen). */
    private void neutralGlass() {
        int color = liteOn() ? 0xFF0B1020 : inkOn() ? inkSky.glassColor(skyCode(), inkHour())
                : skyOn() ? weatherSky.glassColor(skyCode(), Math.max(0, skyNight))
                : blend(0xFFEBEBF0, 0xFF141416, night);
        inkGlass = color;
        java.util.Arrays.fill(neutralFrostPx, color);
        java.util.Arrays.fill(neutralGlassPx, color);
        scene.setFrost(neutralFrostPx);
        scene.setGlassImage(neutralGlassPx);
        nightPair = false;
    }

    /** What the frosted glass shows (drawer, toasts): the blurred photo, darkened at night. */
    private int[] frostOf(Backdrop b) {
        if (b.nightFrost == null || night <= 0.001f) return b.frost;
        if (night >= 0.999f) return b.nightFrost;
        if (b != bgTo) return night < 0.5f ? b.frost : b.nightFrost;
        for (int i = 0; i < frostNight.length; i++) frostNight[i] = mix(b.frost[i], b.nightFrost[i], night);
        return frostNight;
    }

    // MARK: - Night look

    /** Day or night right now (from the sun at your location); `animate`: with the transition. */
    private void checkNight(boolean animate) {
        // Rain and storms darken the weather sky enough for white text; on the ink mountains only storms do.
        boolean dark = inkOn() ? WeatherSky.kind(skyCode()) == WeatherSky.STORM : WeatherSky.dark(skyCode());
        // The Movie wallpaper is a dark billboard at any hour: white text, smoked glass
        boolean want = picksOn() || liteOn() || skyIsNight() || skyOn() && Prefs.theme().equals("auto") && dark;
        if (want == nightTarget) return;
        nightTarget = want;
        if (animate && running) {
            nightFrom = night;
            nightAt = SystemClock.uptimeMillis();
        } else {
            night = want ? 1 : 0;
            nightAt = 0;
            nightChanged();
        }
    }

    /** Advances the day ⇄ night transition; true while it runs. */
    private boolean tickNight(long up) {
        if (nightAt == 0) return false;
        float t = Ui.clamp((up - nightAt) / NIGHT_MS), to = nightTarget ? 1 : 0;
        night = nightFrom + (to - nightFrom) * t * t * (3 - 2 * t);
        if (t >= 1) {
            night = to;
            nightAt = 0;
        }
        nightChanged();
        return true;
    }

    /** Redraws for the current night value (the glass now reads the lightened, blended or darkened photo). */
    private void nightChanged() {
        if (bgFadeAt == 0 && bgTo != null && bgTo.lightGlass != null) {
            scene.setFrost(frostOf(bgTo));
            if (nightAt != 0 && bgTo.nightGlass != null) {
                if (!nightPair) {
                    scene.setGlassImages(bgTo.lightGlass, bgTo.nightGlass);
                    nightPair = true;
                }
                scene.setGlassMix(night);
            } else {
                scene.setGlassImage(glassOf(bgTo));
                nightPair = false;
            }
        } else if (bgFadeAt == 0 && bgTo == null) {
            neutralGlass();
        }
        heroDirty = statusDirty = tilesDirty = drawerDirty = true;
        sky.invalidate();
        platter.invalidate();
    }

    /** How dark it is: 0 = day, 1 = night (in between during the transition). */
    private float dark() {
        return group >= 0 && group < groupInk.length && toneOn() ? Math.max(night, groupInk[group]) : night;
    }

    /** Transparent glass over a live scene, without the Liquid Glass shader, once the scene has been read. */
    private boolean clearOn() {
        return glassTone.ready && skyOn() && !scene.hasLiquid() && Prefs.glass().equals("clear");
    }

    /** The "Flat" look over a live scene: every panel in one see-through color, the scene's own (flatPanel). */
    private boolean flatOn() { return skyOn() && Prefs.glass().equals("flat"); }

    /** The text follows the scene (GlassTone), group by group on clear glass, as one on flat panels. */
    private boolean toneOn() { return flatOn() || clearOn(); }

    /**
     * Reads the scene behind the transparent glass or the flat panels (every 30 s, or when the scenery, the weather or the light changes) and
     * fades each group's text to dark or white. True while it fades.
     */
    private boolean tickTone(long up, float dt, boolean moving) {
        if (toneFailed || w == 0 || !skyOn() || scene.hasLiquid() && !flatOn()) return false;
        int now = ((flatOn() ? 7 : 0) + Prefs.art() * 31 + skyCode()) * 31 + (int) (inkHour() * 4);
        if (!moving && inkSky.arrived >= 1 && !lastLook.on() && (toneAt < 0 || now != toneFor || up - toneAt >= 30_000)) {
            toneAt = up;
            toneFor = now;
            readTone();
        }
        boolean fading = false;
        for (int i = 0; i < groupInk.length; i++) {
            float to = whiteInk[i] ? 1 : 0;
            if (groupInk[i] == to) continue;
            groupInk[i] = to > groupInk[i] ? Math.min(to, groupInk[i] + dt * 2) : Math.max(to, groupInk[i] - dt * 2);
            fading = true;
        }
        if (fading) redrawGlass();
        return fading;
    }

    private void readTone() {
        try {
            if (toneImage == null) toneImage = Bitmap.createBitmap(GlassTone.W, GlassTone.H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(toneImage);
            c.scale(GlassTone.W / (float) w, GlassTone.H / (float) h);
            skyVeilOff = true;
            inkSky.whole = true;
            try {
                drawLightSky(c);
            } finally {
                inkSky.whole = false;
                skyVeilOff = false;
            }
            toneImage.getPixels(glassTone.px, 0, GlassTone.W, 0, 0, GlassTone.W, GlassTone.H);
        } catch (RuntimeException e) {
            AppLog.w("glass tone: " + e);
            toneFailed = true;
            return;
        }
        glassTone.readFlat();
        boolean first = !glassTone.ready;
        glassTone.ready = true;
        toneRect.set(cPill);
        if (cPill.isEmpty()) toneRect.set(MARGIN * k, 67 * k, (MARGIN + 660) * k, 665 * k);
        else if (cFlip) toneRect.bottom = cStrip.isEmpty() ? flip.panel.bottom : cStrip.bottom;
        else toneRect.bottom = cDate.bottom;
        whiteInk[G_CLOCK] = glassTone.white(toneRect, w, h, whiteInk[G_CLOCK]);
        if (!quotesChip.isEmpty()) whiteInk[G_RATES] = glassTone.white(quotesChip, w, h, whiteInk[G_RATES]);
        if (!lightButtons.isEmpty()) {
            toneRect.set(topRects[CATS]);
            toneRect.right = topRects[CATS + lightButtons.size() - 1].right;
            whiteInk[G_BUTTONS] = glassTone.white(toneRect, w, h, whiteInk[G_BUTTONS]);
        }
        toneRect.set(MARGIN * k, (ROW_TITLE - 26) * k, CONTENT_R * k, (CARDS_TOP + CARDS_H) * k);
        whiteInk[G_DRAWER] = glassTone.white(toneRect, w, h, whiteInk[G_DRAWER]);
        whiteInk[G_SHELF] = false;
        if (flatOn()) {
            boolean white = glassTone.white(flatWhite);
            flatWhite = white;
            java.util.Arrays.fill(whiteInk, white);
        }
        if (first) for (int i = 0; i < groupInk.length; i++) groupInk[i] = whiteInk[i] ? 1 : 0;
        redrawGlass();
    }

    private void redrawGlass() {
        heroLayer.invalidate();
        status.invalidate();
        platter.invalidate();
        tiles.invalidate();
        drawerLayer.invalidate();
    }

    /**
     * The transparent glass's tint on `r`: as clear as the panel's text allows, by day (dark or white text) and at night (always
     * white: smoke only where the scene is bright). The drawer's counts its veil in; wallpapers that aren't a live scene keep one tint.
     */
    private int clearTint(RectF r) {
        int day = Ui.alpha(0xFFFFFFFF, 0.42f), smoke = Ui.alpha(0xFF0B0B0D, 0.24f);
        if (group != G_NONE && clearOn()) {
            float under = group == G_DRAWER ? clearVeil() : 0;
            smoke = group == G_SHELF ? glassTone.shelf(r, w, h) : glassTone.tint(r, w, h, 1, under);
            day = group == G_SHELF ? smoke : glassTone.tint(r, w, h, groupInk[group], under);
        }
        return blend(day, smoke, night);
    }

    /** The day color or the night color, depending on the night value (blended during the transition). */
    private int tone(int onLight, int onDark) {
        return blend(onLight, onDark, dark());
    }

    private float tone(float onLight, float onDark) {
        return onLight + (onDark - onLight) * dark();
    }

    /** Text colors for the current night value (dark by day, white at night). */
    private void applyTone() {
        lTitle.setColor(tone(L_INK, WHITE));
        lTab.setColor(tone(L_DIM, 0xFF8E8E93));
        lTabOn.setColor(tone(L_INK, WHITE));
        lCardTitle.setColor(tone(L_INK, WHITE));
        lCardMeta.setColor(tone(L_DIM, 0xFF98989D));
        lQuote.setColor(tone(L_FAINT, 0xB8FFFFFF));
        lTip.setColor(tone(L_INK, WHITE));
        lDate.setColor(tone(L_DIM, 0xFF98989D));
        lClock.setColor(tone(L_INK, WHITE));
        lWeather.setColor(tone(L_DIM, 0xFF98989D));
        lClockQuote.setColor(tone(L_DIM, 0xFF98989D));
        staleQuote.setColor(tone(L_FAINT, 0x99FFFFFF));
        if (skyOn()) {
            // On the sky the greys get lost: deep navy by day, bright white at night (still a step below the titles).
            int dim = tone(0xFF15263C, 0xE6FFFFFF), faint = tone(0xD915263C, 0xBFFFFFFF);
            for (Paint p : new Paint[] {lTab, lCardMeta, lDate, lWeather, lClockQuote}) p.setColor(dim);
            lQuote.setColor(faint);
            staleQuote.setColor(faint);
            lTitle.setColor(tone(0xFF0B1626, WHITE));
            lClock.setColor(tone(0xFF0B1626, WHITE));
        }
        lAmPm.setColor(lClock.getColor());
    }

    private boolean tickBackgroundFade(long up) {
        if (bgFadeAt == 0) return false;
        float e = fadeEase(bgFadeAt, up);
        if (bgTo != null && bgFrom != null && glassOf(bgFrom) != null && glassOf(bgTo) != null) {
            if (drawerLayer.getVisibility() == VISIBLE || toast != null) {
                int[] from = frostOf(bgFrom), to = frostOf(bgTo);
                for (int i = 0; i < frostMix.length; i++) frostMix[i] = mix(from[i], to[i], e);
                scene.setFrost(frostMix);
            }
            scene.setGlassMix(e);
        }
        if (e >= 1) {
            bgFadeAt = 0;
            bgFrom = null;
            if (bgTo == null) {
                neutralGlass();
            } else {
                scene.setFrost(frostOf(bgTo));
                if (glassOf(bgTo) != null) scene.setGlassImage(glassOf(bgTo));
            }
        }
        return true;
    }

    private boolean tickHeroFade(long up) {
        if (heroFadeAt == 0) return false;
        if (fadeEase(heroFadeAt, up) >= 1) {
            heroFadeAt = 0;
            heroFrom = null;
        }
        return true;
    }

    private float fadeEase(long start, long up) {
        return fadeEase(start, up, FADE_MS);
    }

    private static float fadeEase(long start, long up, float duration) {
        float t = Ui.clamp((up - start) / duration);
        return t * t * (3 - 2 * t);
    }

    private static int mix(int a, int b, float f) {
        int r = Math.round(((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f);
        int g = Math.round(((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f);
        int bl = Math.round((a & 255) * (1 - f) + (b & 255) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    // MARK: - Background

    private void drawSky(Canvas c) {
        drawLightSky(c);
    }

    /** How much the drawer's veil lightens (by day) or darkens (at night) the sky: 0 closed. */
    private float skyVeil() {
        if (flatOn()) return 0;   // the panels are enough
        return (clearOn() ? clearVeil() : tone(0.32f, 0.42f)) * Ui.clamp(drawer.value);
    }

    /** With clear glass the scene keeps its colors under the drawer: only a light veil, dark under white text, white under dark. */
    private float clearVeil() {
        return 0.12f + 0.16f * drawerDark();
    }

    private int flatColor() {
        return glassTone.ready ? glassTone.flat(drawerDark()) : blend(0xFFF4F5F5, 0xFF0A0F12, drawerDark());
    }

    private float drawerDark() {
        return toneOn() ? Math.max(night, groupInk[G_DRAWER]) : night;
    }

    /** Blends a color on top (the drawer's veil) as part of drawing the image, without another layer. */
    private android.graphics.ColorFilter veil(float amount, int color) {
        if (amount <= 0.002f) return null;
        amount = Math.round(amount * 255) / 255f;
        if (amount == veilAmount && color == veilColor) return veilFilter;
        veilAmount = amount;
        veilColor = color;
        float keep = 1 - amount;
        return veilFilter = new android.graphics.ColorMatrixColorFilter(new float[] {
            keep, 0, 0, 0, ((color >> 16) & 255) * amount,
            0, keep, 0, 0, ((color >> 8) & 255) * amount,
            0, 0, keep, 0, (color & 255) * amount,
            0, 0, 0, 1, 0});
    }

    private void drawImage(Canvas c, Bitmap image, float alpha) {
        if (image == null || alpha <= 0.004f) return;
        imagePaint.setAlpha(Math.round(255 * Math.min(1, alpha)));
        c.drawBitmap(image, null, screen, imagePaint);
    }

    // MARK: - Hero

    private static void text(Canvas c, String s, float x, float y, Paint p, int color, float alpha) {
        if (s == null || s.isEmpty()) return;
        p.setColor(Ui.alpha(color, alpha));
        c.drawText(s, x, y, p);
    }

    // MARK: - Corner capsule: time and weather (when the hero shows a recommendation) and icon-only buttons

    /** Live TV, the inputs with a device on, All Apps and Settings. */
    private static List<HomeApps.Item> statusList(Context c) {
        List<HomeApps.Item> list = new ArrayList<>();
        list.addAll(HomeApps.shortcuts(c));
        list.add(HomeApps.settings());
        return list;
    }

    private void setStatusItems(List<HomeApps.Item> list) {
        boolean same = list.size() == statusItems.size();
        for (int i = 0; same && i < list.size(); i++) same = list.get(i).key.equals(statusItems.get(i).key);
        String focusedKey = statusIndex < statusItems.size() ? statusItems.get(statusIndex).key : null;
        statusItems = list;
        if (!same || statusFocus.length != list.size()) {
            statusFocus = new Spring[list.size()];
            statusRects = new RectF[list.size()];
            int index = Math.min(statusIndex, Math.max(0, list.size() - 1));
            for (int i = 0; i < statusFocus.length; i++) {
                statusFocus[i] = new Spring(0.26f, 0.85f, 0);
                statusRects[i] = new RectF();
                if (list.get(i).key.equals(focusedKey)) index = i;   // a device came on: keep focus on the same button
            }
            statusIndex = index;
            if (zone == Z_STATUS && list.isEmpty()) zone = Z_SHELF;
            aim(statusFocus, zone == Z_STATUS ? statusIndex : -1, true);   // only the capsule's springs
            statusDirty = true;
        }
        layoutStatus();
    }

    private boolean showInfo() {
        return hero != null && !hero.clock;
    }

    private void layoutStatus() {
        if (capsuleText == null) return;
        int n = statusItems.size();
        float b = BUTTON * k, gap = 4 * k, pad = 6 * k;
        float info = 0;
        if (showInfo()) {
            info = 26 * k + capsuleText.measureText(clockText);
            HomeData.Weather wx = data.weather;
            if (!Double.isNaN(wx.temp) && Prefs.weather()) {
                info += 22 * k + Symbols.width(getContext(), Symbols.weather(wx.code, wx.isDay), 24 * k) + 8 * k
                        + capsuleText.measureText(HomeData.degrees(wx.temp));
            }
            info += 22 * k;
        }
        capsuleInfoW = info;
        float buttons = n * b + Math.max(0, n - 1) * gap;
        float right = CONTENT_R * k, top = CAPSULE_TOP * k;
        float left = right - pad - buttons - (info > 0 ? info + 12 * k : pad);
        capsuleRect.set(left, top, right, top + CAPSULE_H * k);
        float x = right - pad - buttons, cy = capsuleRect.centerY();
        for (int i = 0; i < n; i++) {
            statusRects[i].set(x, cy - b / 2, x + b, cy + b / 2);
            x += b + gap;
        }
        statusDirty = true;
    }

    // MARK: - Quotes and shelf

    private void setShelf(List<HomeApps.Item> list) {
        // The camera, if one is set up and on (Settings → Widgets): always last, in its own glass
        String cameraUrl = Prefs.camera() ? Prefs.cameraUrl() : "";
        if (camera != null && !camera.uri.equals(cameraUrl)) {
            // Turned off, or a new address: the old camera's still doesn't belong to the new one
            if (cameraPopup != null) cameraPopup.dismiss();
            if (cameraThumb != null) cameraThumb.forget();
            camera = null;
            cameraThumb = null;
        }
        if (!cameraUrl.isEmpty()) {
            if (camera == null) {
                camera = HomeApps.camera(Config.CCTV_NAME.isEmpty() ? "CCTV" : Config.CCTV_NAME, cameraUrl);
                cameraThumb = new CameraThumb(getContext(), cameraUrl);
                Bitmap last = cameraThumb.cached();
                if (last != null) camera.tile = last;
                refreshCameraStill();
            }
            list = new ArrayList<>(list);
            list.add(camera);
        }
        wake();
        cancelReorder(true);    // the list changed under the move (an app installed or removed)
        tileShaders = new LinearGradient[0];
        boolean same = list.size() == shelf.size();
        for (int i = 0; same && i < list.size(); i++) same = list.get(i).key.equals(shelf.get(i).key);
        shelf = list;
        if (!same || tileFocus.length != list.size()) {
            tileFocus = new Spring[list.size()];
            tileSlide = new Spring[list.size()];
            tileRects = new RectF[list.size()];
            for (int i = 0; i < tileFocus.length; i++) {
                tileFocus[i] = new Spring(0.34f, 0.74f, 0);
                tileSlide[i] = new Spring(0.32f, 0.86f, 0);
                tileRects[i] = new RectF();
            }
            shelfIndex = Math.min(shelfIndex, Math.max(0, list.size() - 1));
            retarget(true);
            layoutShelf();
        }
        tilesDirty = true;
        platter.invalidate();
    }

    private void layoutShelf() {
        int n = shelf.size();
        float pad = SHELF_PAD * k, gap = TILE_GAP * k;
        float full = (CONTENT_R - MARGIN) * k;
        // Tiles in the TV banners' own 16:9, so an app's art is never stretched; never taller than L_TILE_H. The glass
        // keeps its bottom edge, so with more apps it only gets lower.
        // The camera (last) sits in its own glass: the apps' glass ends, a short gap, then the camera's.
        boolean cam = n > 1 && shelf.get(n - 1).kind == HomeApps.CAMERA;
        int apps = cam ? n - 1 : n;
        float sep = CAMERA_GAP * k, extra = cam ? sep + 2 * pad - gap : 0;
        float tw = Math.min(L_TILE_H * 16f / 9 * k, (full - Math.max(0, n - 1) * gap - extra) / Math.max(1, n));
        float th = tw * 9f / 16;
        float width = n * tw + Math.max(0, n - 1) * gap + extra, left = (w - width) / 2f;
        float top = (L_PLATTER_TOP + L_TILE_H) * k - th;
        float appsWidth = apps * tw + Math.max(0, apps - 1) * gap;
        platterRect.set(left - pad, top, left + appsWidth + pad, top + th + 2 * pad);
        float x = left, y = top + pad;
        for (int i = 0; i < apps; i++) {
            tileRects[i].set(x, y, x + tw, y + th);
            x += tw + gap;
        }
        if (cam) {
            float cx = platterRect.right + sep + pad;
            tileRects[n - 1].set(cx, y, cx + tw, y + th);
            cameraRect.set(cx - pad, top, cx + tw + pad, top + th + 2 * pad);
        } else {
            cameraRect.setEmpty();
        }
        crispLogos.clear();
    }

    /** A live scene's rain landing on the shelf's glass, under the app tiles. */
    private void drawShelfRain(Canvas c) {
        if (wetNow == 0 || !inkOn() || shelf.isEmpty()) return;
        float seen = (1 - Ui.clamp(sheet.value)) * Ui.clamp(inkSky.arrived), radius = (TILE_RADIUS + SHELF_PAD) * k;
        float t = Prefs.wallpaperMotion() ? InkSky.seconds(SystemClock.uptimeMillis()) : 0;
        splashes.drawShelf(c, inkSky.rain, platterRect, radius, quotesChip, 0, t, seen, wetFlying, k, wetNow == 1);
        splashes.drawShelf(c, inkSky.rain, cameraRect, radius, quotesChip, 2000, t, seen, wetFlying, k, wetNow == 1);
    }

    /** Shelf layer: the glass bar and its shadow (it only changes with the background). */
    private void drawPlatter(Canvas c) {
        if (shelf.isEmpty()) return;
        float radius = (TILE_RADIUS + SHELF_PAD) * k;
        if (flatOn()) {
            flatPanel(c, platterRect, radius, 1);
            if (!cameraRect.isEmpty()) flatPanel(c, cameraRect, radius, 1);
        } else {
            drawShelfGlass(c, radius);
        }
        drawRates(c);
    }

    private void drawShelfGlass(Canvas c, float radius) {
        tmp.set(platterRect);
        tmp.offset(0, 18 * k);
        shadow.setColor(tone(0x1F000000, clearOn() ? 0x2E000000 : 0x52000000));   // it shows through the clear glass
        shadows.draw(c, tmp, radius, SHADOW_BLUR * k, shadow);
        group = G_SHELF;
        if (!clearGlass(c, platterRect, radius)) {
            scene.liquid(c, platterRect, radius, tone(0xFFFFFFFF, SMOKE), tone(0.42f, 0.12f), tone(0.03f, 0.08f),
                    tone(30, 34) * k, tone(22, 28) * k, tone(0.65f, 0.95f), 1);
        }
        if (!cameraRect.isEmpty()) {
            tmp.set(cameraRect);
            tmp.offset(0, 18 * k);
            shadows.draw(c, tmp, radius, SHADOW_BLUR * k, shadow);
            if (!clearGlass(c, cameraRect, radius)) {
                scene.liquid(c, cameraRect, radius, tone(0xFFFFFFFF, SMOKE), tone(0.42f, 0.12f), tone(0.03f, 0.08f),
                        tone(30, 34) * k, tone(22, 28) * k, tone(0.65f, 0.95f), 1);
            }
        }
        group = G_NONE;
    }

    private void drawRates(Canvas c) {
        // Clock layout: the rates just above the shelf, at the right, at the text size from Settings (scaled from
        // that corner)
        quotesChip.setEmpty();
        if (!picksOn() && !liteOn() && HomeData.coinCount() > 0) {
            float s = Prefs.textScale(), right = quotesRight(), base = quotesBase();
            c.save();
            c.scale(s, s, right, base);
            group = G_RATES;
            drawQuotes(c);
            group = G_NONE;
            c.restore();
            if (!quotesChip.isEmpty()) {
                quotesChip.set(right + (quotesChip.left - right) * s, base + (quotesChip.top - base) * s, right + (quotesChip.right - right) * s,
                        base + (quotesChip.bottom - base) * s);
            }
        }
    }

    /** The quotes row's text and sizes, for one set of coins, prices and text size. */
    private final class Quotes {
        final int[] coins;
        final double[] prices;
        final float size, cap, halfCap;
        final String[] values;
        final float[] glyphs, widths;

        Quotes(int[] coins, double[] all, Paint text) {
            this.coins = coins;
            size = text.getTextSize();
            cap = Ui.cap(text);
            halfCap = Ui.halfCap(text);
            int n = coins.length;
            prices = new double[n];
            values = new String[n];
            glyphs = new float[n];
            widths = new float[n];
            for (int i = 0; i < n; i++) {
                prices[i] = all[coins[i]];
                values[i] = HomeData.compact(prices[i]);
                glyphs[i] = Glyphs.width(getContext(), HomeData.COINS[coins[i]], cap);
                widths[i] = text.measureText(values[i]);
            }
        }

        boolean matches(int[] now, double[] all, float textSize) {
            if (now != coins || textSize != size) return false;
            for (int i = 0; i < coins.length; i++) if (Double.compare(all[coins[i]], prices[i]) != 0) return false;
            return true;
        }
    }

    private Quotes quotes;

    /** Coin logo + price in the configured currency, in a row at the right end of the tab bar. */
    /** The quotes' right edge: the end of the shelf's glass (the camera's, if there is one). */
    private float quotesRight() {
        return platterRect.isEmpty() ? CONTENT_R * k : (cameraRect.isEmpty() ? platterRect : cameraRect).right - SHELF_PAD * k;
    }

    /** The clock layout's quotes: their baseline, a little above the shelf's glass. */
    private float quotesBase() {
        float top = platterRect.isEmpty() ? L_PLATTER_TOP * k : Math.min(platterRect.top, cameraRect.isEmpty() ? platterRect.top : cameraRect.top);
        return top - 30 * k;
    }

    private void drawQuotes(Canvas c) {
        boolean clock = !picksOn();
        float right = quotesRight();
        applyTone();
        Paint text = clock ? lClockQuote : lQuote;
        // The corner buttons' names appear in this row: the quotes fade out while one of them has focus.
        float fade = 1;
        for (int i = CATS; i < CATS + lightButtons.size() && !clock; i++) fade = Math.min(fade, 1 - Ui.clamp(topFocus[i].value));
        if (fade <= 0.01f) return;
        int textColor = text.getColor();
        text.setColor(Ui.alpha(textColor, fade));
        int n = HomeData.coinCount();
        if (n == 0) { text.setColor(textColor); return; }
        // Measured once per set of prices: this row is redrawn on every frame of the cards' focus animation, and
        // measuring text there cost ~3 ms a frame on a Mi Box 3.
        int[] coins = HomeData.active();
        Quotes q = quotes;
        if (q == null || !q.matches(coins, data.prices, text.getTextSize())) {
            q = quotes = new Quotes(coins, data.prices, text);
        }
        // On the tab row, at the right.
        float base = clock ? quotesBase() : (L_TABBAR_TOP + L_TABBAR_H / 2) * k + q.halfCap;
        float cap = q.cap, gap = (clock ? 8 : 6) * k, spacing = (clock ? 32 : 24) * k;
        float total = spacing * (n - 1);
        for (int i = 0; i < n; i++) total += q.glyphs[i] + gap + q.widths[i];
        float x = right - total;
        if (clock && Prefs.liveScene()) {   // the scene's lines and trees run through the numbers: they sit on a chip of glass
            tmp.set(x - 24 * k, base - cap - 15 * k, right + 24 * k, base + 15 * k);
            quotesChip.set(tmp);
            if (flatOn()) flatPanel(c, tmp, tmp.height() / 2, 1);
            else if (!clearOn() || !clearGlass(c, tmp, tmp.height() / 2)) glassChip(c, tmp, tmp.height() / 2);
        }
        int coinColor = clock ? text.getColor() : Ui.alpha(tone(0xB38E8E93, 0x8CFFFFFF), fade);
        for (int i = 0; i < n; i++) {
            Glyphs.coin(getContext(), c, HomeData.COINS[coins[i]], x + q.glyphs[i] / 2, base - cap / 2, cap, coinColor);
            x += q.glyphs[i] + gap;
            c.drawText(q.values[i], x, base, text);
            x += q.widths[i] + spacing;
        }
        text.setColor(textColor);
        String stale = HomeData.staleness(data.pricesAt, HomeData.pricesEvery());
        if (stale.isEmpty()) return;
        c.drawText(stale, right - total - (clock && Prefs.liveScene() ? 40 : 24) * k, base, staleQuote);
    }

    private void drawTiles(Canvas c) {
        // The focused one last: it grows over its neighbors without being covered by them.
        int top = -1;
        float most = 0.02f;
        for (int i = 0; i < shelf.size(); i++) {
            if (tileFocus[i].value > most) {
                most = tileFocus[i].value;
                top = i;
            }
        }
        if (liftIndex >= 0 && liftIndex < shelf.size() && moveLift.value > 0.02f) top = liftIndex;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < shelf.size(); i++) {
                if ((pass == 0) == (i == top)) continue;
                // Moving apps: the tile slides from where it was and the lifted one wiggles (only then: no extra work
                // otherwise).
                float dx = i < tileSlide.length ? tileSlide[i].value : 0;
                float angle = i == liftIndex ? wiggle * moveLift.value : 0;
                if (dx == 0 && angle == 0) {
                    drawShelfTile(c, i);
                    if (pass == 1) drawTileEdge(c, i);
                    continue;
                }
                c.save();
                c.translate(dx, 0);
                c.rotate(angle, tileRects[i].centerX(), tileRects[i].centerY());
                drawShelfTile(c, i);
                drawTileEdge(c, i);
                c.restore();
            }
            // The edges of the icons at their place, one after the other: the GPU draws them all in one go
            for (int i = 0; pass == 0 && i < shelf.size(); i++) {
                boolean aside = i < tileSlide.length && tileSlide[i].value != 0 || i == liftIndex && wiggle * moveLift.value != 0;
                if (i != top && !aside) drawTileEdge(c, i);
            }
        }
    }

    /** On clear glass, a fine edge of light: dark icons over the dark scene the glass lets through. */
    private void drawTileEdge(Canvas c, int i) {
        if (!toneOn()) return;
        float l = i == liftIndex ? Math.max(0, moveLift.value) : 0, s = 1 + FOCUS_GROW * tileFocus[i].value + LIFT_GROW * l;
        RectF base = tileRects[i];
        float x = base.width() * s / 2, y = base.height() * s / 2, r = TILE_RADIUS * k * s;
        cell.set(base.centerX() - x, base.centerY() - y, base.centerX() + x, base.centerY() + y);
        tileEdge.setStyle(Paint.Style.STROKE);
        tileEdge.setStrokeWidth(Math.max(1, 1.5f * k));
        tileEdge.setColor(Ui.alpha(0xFFFFFFFF, 0.2f - 0.06f * night));
        c.drawRoundRect(cell, r, r, tileEdge);
    }

    /**
     * App icon like the ones in the tvOS 27 Dock: the brand color edge to edge (a soft gradient) with the logo.
     * Focused: it grows 20% from the center, with a deep shadow (it "rises" toward the viewer) and a subtle glow at the
     * top. No border and no reflection, as Apple does it.
     */
    private void drawShelfTile(Canvas c, int i) {
        HomeApps.Item it = shelf.get(i);
        // Lifted to be moved: a little bigger than focused, with a deeper shadow.
        float l = i == liftIndex ? Math.max(0, moveLift.value) : 0;
        float f = tileFocus[i].value, fc = Ui.clamp(f), s = 1 + FOCUS_GROW * f + LIFT_GROW * l;
        RectF base = tileRects[i];
        float bw = base.width(), bh = base.height(), r0 = TILE_RADIUS * k;
        float cx = base.centerX(), cy = base.centerY();
        cell.set(cx - bw * s / 2, cy - bh * s / 2, cx + bw * s / 2, cy + bh * s / 2);
        float r = r0 * s;
        // Shadow at the resting icon size, enlarged by the transform (so the blur stays cached): short at rest, deep
        // and lower when focused.
        c.save();
        c.translate(cx, cy);
        c.scale(s, s);
        tmp.set(-bw / 2, -bh / 2, bw / 2, bh / 2);
        tmp.offset(0, (4 + 14 * f + 6 * l) * k);
        shadowDeep.setColor(Ui.alpha(0xFF000000, tone(0.14f, 0.3f) + tone(0.18f, 0.3f) * fc + 0.14f * Ui.clamp(l)));
        shadows.draw(c, tmp, r0, DEEP_BLUR * k, shadowDeep);
        c.restore();
        int[] style = TILE_STYLE.get(it.key);
        if (it.logo != null && style != null) {
            if (tileShaders.length != shelf.size() || tileShaderH != bh) {
                tileShaders = new LinearGradient[shelf.size()];
                tileShaderH = bh;
                tileGlow = new LinearGradient(0, -bh / 2, 0, 0, 0x14FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            }
            if (tileShaders[i] == null) {
                tileShaders[i] = new LinearGradient(0, -bh / 2, 0, bh / 2, style[0], style[1], Shader.TileMode.CLAMP);
            }
            c.save();
            c.translate(cx, cy);
            c.scale(s, s);
            tmp.set(-bw / 2, -bh / 2, bw / 2, bh / 2);
            tileFill.setShader(tileShaders[i]);
            tileFill.setAlpha(255);
            c.drawRoundRect(tmp, r0, r0, tileFill);
            if (fc > 0.01f) {
                tileFill.setShader(tileGlow);
                tileFill.setAlpha(Math.round(255 * fc));
                c.drawRoundRect(tmp, r0, r0, tileFill);
                tileFill.setAlpha(255);
            }
            tileFill.setShader(null);
            c.restore();
            drawLogo(c, it, cell, s, style[2]);
        } else if (it.logo != null) {
            tileFill.setShader(null);
            tileFill.setColor(0xFF161618);
            c.drawRoundRect(cell, r, r, tileFill);
            drawLogo(c, it, cell, s, 0);
        } else {
            if (it.tile != null) roundImage(c, it.tile, cell, r);
        }
    }

    /**
     * `image` stretched over `cell`, with corners of radius `r`. Android 12+ clips to the rounded shape; on Android 9 to
     * 11 that anti-aliased clip costs the GPU a mask on every frame of a focus animation (measured on a Mi Box 3: most of
     * a 49 ms frame), so there the image is the shader of a rounded rectangle instead, which looks the same.
     */
    private void roundImage(Canvas c, Bitmap image, RectF cell, float r) {
        if (!Ui.LEGACY) {
            clip.reset();
            clip.addRoundRect(cell, r, r, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            c.drawBitmap(image, null, cell, bitmapPaint);
            c.restore();
            return;
        }
        BitmapShader shader = imageShaders.get(image);
        if (shader == null) {
            shader = new BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            imageShaders.put(image, shader);
        }
        imageMatrix.setScale(cell.width() / image.getWidth(), cell.height() / image.getHeight());
        imageMatrix.postTranslate(cell.left, cell.top);
        shader.setLocalMatrix(imageMatrix);
        imageFill.setShader(shader);
        c.drawRoundRect(cell, r, r, imageFill);
        imageFill.setShader(null);
    }

    /**
     * Logo at its "optical" size (all with the same amount of ink, plus each one's own adjustment, never past 80% × 62%
     * of the tile), centered and already filtered down to the focused tile size and to the resting one: focused or at
     * rest it is drawn pixel for pixel, without resampling (on a 720p UI, shrinking at draw time made it look jagged).
     */
    private void drawLogo(Canvas c, HomeApps.Item it, RectF box, float s, int mode) {
        boolean rest = s < 1 + FOCUS_GROW / 2;
        Bitmap logo = crispLogo(it, mode == 2 && it.logoDark != null, rest);
        if (logo == null) return;
        float scale = rest ? s : s / (1 + FOCUS_GROW);
        float dw = logo.getWidth() * scale, dh = logo.getHeight() * scale;
        float left = box.centerX() - dw / 2, top = box.centerY() - dh / 2;
        if (rest ? Math.abs(scale - 1) < 0.002f : scale > 0.998f) {
            left = Math.round(left);
            top = Math.round(top);
        }
        tmp.set(left, top, left + dw, top + dh);
        bitmapPaint.setColorFilter(mode == 1 ? whiteLogo : null);
        c.drawBitmap(logo, null, tmp, bitmapPaint);
        bitmapPaint.setColorFilter(null);
    }

    private Bitmap crispLogo(HomeApps.Item it, boolean dark, boolean rest) {
        Bitmap src = dark ? it.logoDark : it.logo;
        if (tileRects.length == 0) return src;
        String key = it.key + "@" + System.identityHashCode(src) + "@" + Math.round(tileRects[0].width()) + (rest ? "@rest" : "");
        Bitmap cached = crispLogos.get(key);
        if (cached != null) return cached;
        float bw = tileRects[0].width() * (1 + FOCUS_GROW), bh = tileRects[0].height() * (1 + FOCUS_GROW);
        float lw = src.getWidth(), lh = src.getHeight();
        float scale = (float) Math.sqrt(bw * bh * 0.085f / (lw * lh * Math.max(0.08f, it.logoInk))) * it.logoScale;
        scale = Math.min(scale, Math.min(bw * 0.76f / lw, bh * 0.58f / lh));
        if (rest) scale /= 1 + FOCUS_GROW;
        Bitmap out = downscale(src, Math.round(lw * scale), Math.round(lh * scale));
        crispLogos.put(key, out);
        return out;
    }

    /** Halves the size while it can (a 2×2 average, no aliasing), then finishes at the exact size. */
    private static Bitmap downscale(Bitmap src, int w, int h) {
        w = Math.max(1, w);
        h = Math.max(1, h);
        Bitmap b = src;
        while (b.getWidth() / 2 >= w && b.getHeight() / 2 >= h) {
            Bitmap half = Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true);
            if (b != src) b.recycle();
            b = half;
        }
        Bitmap out = Bitmap.createScaledBitmap(b, w, h, true);
        if (b != src && b != out) b.recycle();
        return out;
    }

    // MARK: - Bottom drawer

    private static List<HomeApps.Item> drawerList(Context c) {
        List<HomeApps.Item> list = HomeApps.allInputs(c);
        list.addAll(HomeApps.drawerShortcuts());
        return list;
    }

    private void setDrawerItems(List<HomeApps.Item> list) {
        int inputs = 0;
        while (inputs < list.size() && (list.get(inputs).kind == HomeApps.INPUT || list.get(inputs).kind == HomeApps.LIVE_TV)) inputs++;
        boolean same = list.size() == drawerItems.size();
        for (int i = 0; same && i < list.size(); i++) {
            same = list.get(i).key.equals(drawerItems.get(i).key) && list.get(i).connected == drawerItems.get(i).connected;
        }
        drawerItems = list;
        drawerInputs = inputs;
        if (drawerFocus.length != list.size()) {
            drawerFocus = new Spring[list.size()];
            drawerRects = new RectF[list.size()];
            for (int i = 0; i < drawerFocus.length; i++) {
                drawerFocus[i] = new Spring(0.28f, 0.85f, 0);
                drawerRects[i] = new RectF();
            }
            drawerIndex = Math.min(drawerIndex, Math.max(0, list.size() - 1));
            retarget(true);
        }
        layoutDrawer();
        if (!same) drawerDirty = true;
    }

    private void layoutDrawer() {
        int n = drawerItems.size();
        float left = MARGIN * k, right = CONTENT_R * k;
        float gap = 18 * k, groupGap = 56 * k;
        int groups = drawerInputs > 0 && drawerInputs < n ? 2 : 1;
        float tw = Math.min(230 * k, (right - left - Math.max(0, n - groups) * gap - (groups - 1) * groupGap) / Math.max(1, n));
        float x = left, top = ROW_TOP * k;
        for (int i = 0; i < n; i++) {
            if (i == drawerInputs && i > 0) x += groupGap - gap;
            drawerRects[i].set(x, top, x + tw, top + ROW_H * k);
            x += tw + gap;
        }
        float cardsTop = CARDS_TOP * k, split = left + (right - left) * 0.585f;
        boolean wx = Prefs.weather(), qt = Prefs.quotes() && HomeData.active().length > 0;
        // A card that is off gives its room to the other one.
        weatherCard.set(left, cardsTop, qt ? split - 16 * k : right, cardsTop + CARDS_H * k);
        quotesCard.set(wx ? split + 16 * k : left, cardsTop, right, cardsTop + CARDS_H * k);
        if (Prefs.prayerTimes()) {
            // Weather, prayer times and rates side by side, in proportion; a card that is off gives its room away.
            float cg = 32 * k, ww = wx ? 780 : 0, pw = 440, qw = qt ? 476 : 0;
            float scale = (right - left - cg * ((wx ? 1 : 0) + (qt ? 1 : 0))) / (ww + pw + qw);
            float x0 = left, bottom = cardsTop + CARDS_H * k;
            if (wx) {
                weatherCard.set(x0, cardsTop, x0 + ww * scale, bottom);
                x0 = weatherCard.right + cg;
            }
            prayerCard.set(x0, cardsTop, qt ? x0 + pw * scale : right, bottom);
            if (qt) quotesCard.set(prayerCard.right + cg, cardsTop, right, bottom);
        }
        drawerDirty = true;
    }

    /** The dashboard asked for the inputs: the drawer, on its first input (the home screen is in front). */
    void showInputs() {
        if (!running || drawerItems.isEmpty()) return;
        wake();
        if (sheetOpen) closeSheet();
        openDrawer();
        for (int i = 0; i < drawerItems.size(); i++) {
            if (drawerItems.get(i).kind == HomeApps.INPUT) {
                drawerIndex = i;
                break;
            }
        }
        retarget(false);
    }

    /** The dashboard asked for the camera: its live popup. */
    void showCamera() {
        if (running && camera != null) openCameraPopup(camera);
    }

    boolean hasCamera() {
        return camera != null;
    }

    private void openDrawer() {
        if (drawerItems.isEmpty()) return;
        drawerOpen = true;
        drawer.target = 1;
        zone = Z_DRAWER;
        drawerIndex = shelf.isEmpty() ? 0 : nearest(drawerRects, tileRects[shelfIndex].centerX());
        for (int i = 0; i < drawerFocus.length; i++) drawerFocus[i].snap(i == drawerIndex ? 1 : 0);
        drawerDirty = true;
    }

    private void closeDrawer() {
        drawerOpen = false;
        drawer.target = 0;
        zone = Z_SHELF;
        for (Spring f : drawerFocus) f.snap(0);   // the drawer goes away: its focus doesn't need to animate
        if (!shelf.isEmpty() && drawerIndex < drawerRects.length) shelfIndex = nearest(tileRects, drawerRects[drawerIndex].centerX());
    }

    /** Color for the drawer's text and symbols: dark by day, white at night. */
    private int drawerInk(float alpha) {
        return Ui.alpha(tone(L_INK, 0xFFFFFFFF), alpha);
    }

    /** Glass for a drawer card or button: white by day, smoked at night (both during the transition). */
    private void drawerGlass(Canvas c, RectF r, float radius, float lightTint, int shadowColor, float drop) {
        float dk = dark();
        // Without the Liquid Glass shader, the same light transparent glass as the shelf's and the clock cards'
        if (!scene.hasLiquid() || liteOn()) {
            tmp.set(r);
            tmp.offset(0, drop);
            shadow.setColor(Ui.alpha(shadowColor, 1 - dk * 0.5f));
            shadows.draw(c, tmp, radius, SHADOW_BLUR * k, shadow);
            if (clearGlass(c, r, radius)) return;
        }
        if (dk < 0.999f) {
            tmp.set(r);
            tmp.offset(0, drop);
            shadow.setColor(Ui.alpha(shadowColor, 1 - dk));
            shadows.draw(c, tmp, radius, SHADOW_BLUR * k, shadow);
            scene.glass(c, r, radius, 0xFFFFFFFF, lightTint, 0, 0, 0.02f, 1, 1 - dk);
        }
        if (dk > 0.001f) scene.glass(c, r, radius, SMOKE, 0.4f, 0, 0, 0.02f, 1, dk);
    }

    /** A flat panel: the scene's color at 60%, the least that keeps the text readable over every scene. No shadow: it would show through. */
    private void flatPanel(Canvas c, RectF r, float radius, float alpha) {
        fill.setShader(null);
        fill.setColor(Ui.alpha(flatColor(), 0.6f * alpha));
        c.drawRoundRect(r, radius, radius, fill);
    }

    private void drawerCard(Canvas c, RectF r) {
        if (flatOn()) {
            flatPanel(c, r, 30 * k, 1);
            return;
        }
        drawerGlass(c, r, 30 * k, 0.72f, 0x1A000000, 10 * k);
    }

    private void drawDrawer(Canvas c) {
        if (drawerItems.isEmpty()) return;
        group = G_DRAWER;
        try {
            drawDrawerParts(c);
        } finally {
            group = G_NONE;
        }
    }

    /** The drawer's quieter text: on clear glass the greys get lost over the scene, so only its size sets it apart. */
    private int drawerDim(int onLight, int onDark) {
        return toneOn() ? tone(0xF215263C, 0xFFFFFFFF) : tone(onLight, onDark);
    }

    private void drawRowTitle(Canvas c, String title, float left, float base) {
        if (flatOn()) {   // on a strip of its own, as the rates are
            float mid = base - Ui.cap(rowTitle) / 2;
            tmp.set(left, mid - 21 * k, left + rowTitle.measureText(title) + 40 * k, mid + 21 * k);
            flatPanel(c, tmp, tmp.height() / 2, 1);
            left += 16 * k;
        }
        c.drawText(title, left + 4 * k, base, rowTitle);
    }

    private void drawDrawerParts(Canvas c) {
        rowTitle.setColor(toneOn() ? tone(0xFF15263C, WHITE) : tone(L_DIM, 0xB3FFFFFF));
        // The row titles have no glass behind them: white ones get a soft shadow instead
        if (clearOn() && drawerDark() > 0.5f) rowTitle.setShadowLayer(8 * k, 0, k, 0x99000000);
        else rowTitle.clearShadowLayer();
        cardTitle.setColor(drawerDim(L_DIM, 0xB3FFFFFF));
        cardText.setColor(drawerInk(0.95f));
        cardDim.setColor(drawerDim(L_DIM, 0xADFFFFFF));
        cardDimRight.setColor(drawerDim(L_FAINT, 0x99FFFFFF));
        bigTemp.setColor(drawerInk(1));
        hourPaint.setColor(drawerDim(L_DIM, 0xADFFFFFF));
        hourTemp.setColor(drawerInk(0.95f));
        pricePaint.setColor(drawerInk(0.95f));
        float titleBase = ROW_TITLE * k;
        if (drawerInputs > 0) drawRowTitle(c, Ui.tr("Entradas", "Inputs"), drawerRects[0].left, titleBase);
        if (drawerInputs < drawerItems.size()) drawRowTitle(c, Ui.tr("Atalhos", "Shortcuts"), drawerRects[drawerInputs].left, titleBase);
        int top = -1;
        for (int i = 0; i < drawerItems.size(); i++) if (drawerFocus[i].value > 0.02f && (top < 0 || drawerFocus[i].value > drawerFocus[top].value)) top = i;
        for (int i = 0; i < drawerItems.size(); i++) if (i != top) drawDrawerTile(c, i);
        if (top >= 0) drawDrawerTile(c, top);
        if (Prefs.weather()) drawWeatherCard(c, weatherCard);
        if (Prefs.quotes() && HomeData.active().length > 0) drawQuotesCard(c, quotesCard);
        if (Prefs.prayerTimes()) drawPrayerCard(c, prayerCard);
    }

    /** Prayer Times: today's five times, the next one highlighted, and how long until it. */
    private void drawPrayerCard(Canvas c, RectF r) {
        drawerCard(c, r);
        if (!refreshPrayers()) return;
        if (Ui.LEGACY) prayerSnapshot.draw(c, r, drawerCardsKey() + "|" + prayerMinute, cc -> drawPrayers(cc, r));
        else drawPrayers(c, r);
    }

    private final Snapshot prayerSnapshot = new Snapshot();

    private void drawPrayers(Canvas c, RectF r) {
        float x = r.left + 34 * k, right = r.right - 34 * k;
        c.drawText(Ui.indo ? "Jadwal Sholat" : "Prayer Times", x, r.top + 54 * k, cardTitle);
        c.drawText(prayerCountdown, right, r.top + 54 * k, cardDimRight);
        float cap = Ui.cap(pricePaint);
        for (int i = 0; i < 5; i++) {
            float base = r.top + (106 + 40 * i) * k, mid = base - cap / 2;
            boolean next = i == prayerNext;
            if (next) {
                tmp.set(x - 14 * k, mid - 19 * k, right + 14 * k, mid + 19 * k);
                glassChip(c, tmp, 19 * k);
            }
            int ink = drawerInk(next ? 1 : 0.92f);
            hourTemp.setTextAlign(Paint.Align.LEFT);
            hourTemp.setColor(ink);
            c.drawText(PrayerTimes.name(i), x, base, hourTemp);
            hourTemp.setTextAlign(Paint.Align.CENTER);
            pricePaint.setColor(ink);
            c.drawText(prayerTimeText[i], right, base, pricePaint);
        }
        hourTemp.setColor(drawerInk(0.95f));
        pricePaint.setColor(drawerInk(0.95f));
    }

    /** A small chip of clear glass (the next prayer, a rate's change): a light fill, a bright rim, light on its top. */
    private void glassChip(Canvas c, RectF r, float radius) {
        fill.setShader(null);
        fill.setColor(tone(0x8CFFFFFF, 0x24FFFFFF));
        c.drawRoundRect(r, radius, radius, fill);
        glassRim(c, r, radius);
    }

    /** Square drawer button: symbol and name; an input with no device is dimmed. Focused: white, with dark text. */
    private void drawDrawerTile(Canvas c, int i) {
        HomeApps.Item it = drawerItems.get(i);
        float f = Ui.clamp(drawerFocus[i].value), s = 1 + 0.07f * f;
        RectF base = drawerRects[i];
        float cx = base.centerX(), cy = base.centerY();
        cell.set(cx - base.width() * s / 2, cy - base.height() * s / 2, cx + base.width() * s / 2, cy + base.height() * s / 2);
        float r = 20 * k * s;
        if (f > 0.01f) {
            tmp.set(cell);
            tmp.offset(0, 12 * k * f);
            shadow.setColor(Ui.alpha(0xFF000000, 0.45f * f));
            shadows.draw(c, tmp, r, SHADOW_BLUR * k, shadow);
        }
        if (f < 0.99f && flatOn()) {
            flatPanel(c, cell, r, 1);
        } else if (f < 0.99f) {
            drawerGlass(c, cell, r, 0.7f, 0x14000000, 6 * k);
        }
        if (f > 0.01f) {
            fill.setShader(null);
            fill.setColor(Ui.alpha(WHITE, f));
            c.drawRoundRect(cell, r, r, fill);
        }
        boolean off = it.kind == HomeApps.INPUT && !it.connected;
        int faint = toneOn() ? tone(0x9915263C, 0x99FFFFFF) : tone(0xFF8E8E93, 0x6BFFFFFF);
        int ink = blend(off ? faint : tone(L_INK, 0xF2FFFFFF), INK, f);
        Symbols.draw(getContext(), c, it.symbol, cx, cell.top + cell.height() * 0.4f, 34 * k * s, ink);
        drawerLabel.setColor(ink);
        drawerLabel.setTextSize(23 * k * s);
        float room = cell.width() - 16 * k, wide = drawerLabel.measureText(it.label);
        // A long name ("Home Settings", an input you renamed) shrinks a little before it gets cut.
        if (wide > room) drawerLabel.setTextSize(Math.max(18 * k * s, 23 * k * s * room / wide));
        fitPaint.set(drawerLabel);
        String label = TextUtils.ellipsize(it.label, fitPaint, room, TextUtils.TruncateAt.END).toString();
        c.drawText(label, cx, cell.top + cell.height() * 0.8f, drawerLabel);
        drawerLabel.setTextSize(23 * k);
    }

    /** Weather for your location: now (large), the next 6 hours, and sunrise and sunset. */
    private void drawWeatherCard(Canvas c, RectF r) {
        drawerCard(c, r);
        if (Ui.LEGACY) weatherSnapshot.draw(c, r, drawerCardsKey(), cc -> drawWeather(cc, r));
        else drawWeather(c, r);
    }

    private void drawWeather(Canvas c, RectF r) {
        refreshDrawerText();
        float x = r.left + 34 * k;
        c.drawText(weatherTitle, x, r.top + 54 * k, cardTitle);
        HomeData.Weather wx = textWeather;
        if (Double.isNaN(wx.temp)) {
            c.drawText(Ui.tr("Sem dados do clima agora.", "No weather data right now."), x, r.top + 120 * k, cardDim);
            return;
        }
        String symbol = Symbols.weather(wx.code, wx.isDay);
        float sw = Symbols.width(getContext(), symbol, 52 * k);
        Symbols.draw(getContext(), c, symbol, x + sw / 2, r.top + 132 * k, 52 * k, drawerInk(0.95f));
        c.drawText(nowTemp, x + sw + 18 * k - Ui.leftBearing(bigTemp, nowTemp), r.top + 170 * k, bigTemp);
        c.drawText(HomeData.condition(wx.code, wx.isDay), x, r.top + 220 * k, cardText);
        c.drawText(highLow, x, r.top + 258 * k, cardDim);
        float split = r.left + 392 * k;
        fill.setShader(null);
        fill.setColor(tone(0x1A000000, 0x24FFFFFF));
        c.drawRoundRect(split - k, r.top + 34 * k, split + k, r.bottom - 34 * k, k, k, fill);
        boolean narrow = r.width() < 900 * k;
        if (narrow) {
            // Next to the prayer times: six hours as a 3 × 2 grid, each the hour above its symbol and temperature,
            // so nothing runs together
            float gx = split + 26 * k, gw = (r.right - 26 * k - gx) / 3;
            for (int i = 0; i < wx.hours.size() && i < 6; i++) {
                float hc = gx + gw * (i % 3 + 0.5f), row = r.top + (i < 3 ? 0 : 118) * k;
                c.drawText(hourText[i], hc, row + 92 * k, hourPaint);
                Symbols.draw(getContext(), c, Symbols.weather(wx.hourCode.get(i), wx.hourDay.get(i)), hc - 24 * k,
                        row + 134 * k, 26 * k, drawerInk(0.9f));
                c.drawText(hourTempText[i], hc + 18 * k, row + 134 * k + Ui.halfCap(hourTemp), hourTemp);
            }
            return;   // no room for sunrise and sunset here (Maghrib is the sunset)
        }
        int hours = 6;
        float hx = split + 30 * k, hw = (r.right - 30 * k - hx) / hours;
        for (int i = 0; i < wx.hours.size() && i < hours; i++) {
            float hc = hx + hw * (i + 0.5f);
            c.drawText(hourText[i], hc, r.top + 96 * k, hourPaint);
            Symbols.draw(getContext(), c, Symbols.weather(wx.hourCode.get(i), wx.hourDay.get(i)), hc, r.top + 142 * k, 30 * k, drawerInk(0.9f));
            c.drawText(hourTempText[i], hc, r.top + 196 * k, hourTemp);
        }
        float sx = hx, base = r.top + 258 * k;
        if (wx.sunrise != 0) sx = sunItem(c, "sunrise", sunriseText, sx, base) + 36 * k;
        if (wx.sunset != 0) sunItem(c, "sunset", sunsetText, sx, base);
    }

    private void refreshDrawerText() {
        HomeData.Weather wx = data.weather;
        boolean settings = Prefs.version != textPrefs || !Ui.language.equals(textLanguage);
        textPrefs = Prefs.version;
        textLanguage = Ui.language;
        if (wx != textWeather || settings) {
            textWeather = wx;
            weatherTitle = Prefs.city().isEmpty() ? Ui.tr("Clima", "Weather") : Prefs.city();
            nowTemp = HomeData.degrees(wx.temp);
            highLow = Ui.indo ? "Maks " + HomeData.degrees(wx.max) + "   Min " + HomeData.degrees(wx.min)
                    : Ui.en ? "H:" + HomeData.degrees(wx.max) + "   L:" + HomeData.degrees(wx.min)
                    : "Máx. " + HomeData.degrees(wx.max) + "   Mín. " + HomeData.degrees(wx.min);
            for (int i = 0; i < wx.hours.size() && i < 6; i++) {
                hourText[i] = HomeData.hour(wx.hours.get(i));
                hourTempText[i] = HomeData.degrees(wx.hourTemp.get(i));
            }
            sunriseText = Ui.tr("Nascer ", "Sunrise ") + Ui.time(wx.sunrise);
            sunsetText = Ui.tr("Pôr do sol ", "Sunset ") + Ui.time(wx.sunset);
        }
        long minute = System.currentTimeMillis() / 60_000;
        if (data.pricesAt != textPricesAt || minute != textMinute || settings) {
            textPricesAt = data.pricesAt;
            textMinute = minute;
            String stale = HomeData.staleness(data.pricesAt, HomeData.pricesEvery());
            staleText = !stale.isEmpty() ? Ui.tr("de ", "") + stale
                    : HomeData.RATES ? Ui.tr("desde ontem", "vs. previous day") : Ui.tr("variação em 24 h", "24h change");
            for (int i = 0; i < HomeData.COINS.length; i++) {
                priceText[i] = HomeData.brl(data.prices[i]);
                changeText[i] = HomeData.change(data.changes[i]);
            }
        }
    }

    private float sunItem(Canvas c, String symbol, String label, float x, float base) {
        float size = 22 * k, sw = Symbols.width(getContext(), symbol, size);
        Symbols.draw(getContext(), c, symbol, x + sw / 2, base - Ui.halfCap(cardDim), size, cardDim.getColor());
        c.drawText(label, x + sw + 10 * k, base, cardDim);
        return x + sw + 10 * k + cardDim.measureText(label);
    }

    /** Prices in the configured currency with the 24 h change (green/red, like Apple's Stocks app). */
    private void drawQuotesCard(Canvas c, RectF r) {
        drawerCard(c, r);
        if (Ui.LEGACY) quotesSnapshot.draw(c, r, drawerCardsKey(), cc -> drawPrices(cc, r));
        else drawPrices(c, r);
    }

    /**
     * What the drawer cards show depends on: the data, the settings, the language, day or night, and the minute (the
     * sunrise and sunset, "12 min ago").
     */
    private String drawerCardsKey() {
        return data.weatherAt + "|" + data.pricesAt + "|" + Prefs.version + "|" + Ui.language + "|"
                + Float.floatToIntBits(dark()) + "|" + toneOn() + "|" + (flatOn() ? flatColor() : 0) + "|" + System.currentTimeMillis() / 60_000;
    }

    /**
     * Android 9 to 11: a drawer card's content (its text and symbols, not its glass) kept as a bitmap. The drawer is
     * redrawn on every frame of its focus animation, and laying that text out again took ~15 ms a frame on a Mi Box 3.
     */
    private static final class Snapshot {
        private Bitmap bitmap;
        private String key = "";

        void draw(Canvas c, RectF r, String key, Consumer<Canvas> content) {
            int left = Math.round(r.left), top = Math.round(r.top);
            int w = Math.max(1, Math.round(r.right) - left), h = Math.max(1, Math.round(r.bottom) - top);
            if (bitmap == null || bitmap.getWidth() != w || bitmap.getHeight() != h) {
                bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                this.key = "";
            }
            if (!key.equals(this.key)) {
                bitmap.eraseColor(0);
                Canvas cc = new Canvas(bitmap);
                cc.translate(-left, -top);
                content.accept(cc);
                this.key = key;
            }
            c.drawBitmap(bitmap, left, top, null);
        }
    }

    private final Snapshot weatherSnapshot = new Snapshot(), quotesSnapshot = new Snapshot();

    private void drawPrices(Canvas c, RectF r) {
        float x = r.left + 34 * k, right = r.right - 34 * k;
        refreshDrawerText();
        c.drawText(HomeData.RATES ? "Kurs " + Config.CURRENCY.trim().toUpperCase(java.util.Locale.ROOT) : Ui.tr("Cotações", "Crypto"), x, r.top + 54 * k, cardTitle);
        c.drawText(staleText, right, r.top + 54 * k, cardDimRight);
        float cap = Ui.cap(cardText);
        int[] coins = HomeData.active();
        for (int j = 0; j < coins.length; j++) {
            int i = coins[j];
            float base = r.top + (110 + 52 * j) * k, mid = base - cap / 2;
            if (HomeData.RATES) {
                // Rates: the code ("USD") is the name; the full name doesn't fit next to a rupiah amount.
                c.drawText(HomeData.COINS[i], x, base, cardText);
            } else {
                float gw = Glyphs.width(getContext(), HomeData.COINS[i], cap);
                Glyphs.coin(getContext(), c, HomeData.COINS[i], x + 14 * k, mid, cap, tone(L_DIM, 0xCCFFFFFF));
                c.drawText(HomeData.coinName(i), x + Math.max(gw, 28 * k) / 2 + 30 * k, base, cardText);
            }
            c.drawText(priceText[i], right - 128 * k, base, pricePaint);
            double change = data.changes[i];
            if (Double.isNaN(change)) continue;
            tmp.set(right - 118 * k, mid - 17 * k, right, mid + 17 * k);
            glassChip(c, tmp, 17 * k);
            // A small dot says up (green) or down (red) at a glance; the chip itself stays clear glass
            fill.setShader(null);
            fill.setColor(change >= 0 ? tone(0xFF248A3D, 0xFF30D158) : tone(0xFFD70015, 0xFFFF453A));
            c.drawCircle(tmp.left + 16 * k, mid, 5 * k, fill);
            changePaint.setColor(drawerInk(0.95f));
            c.drawText(changeText[i], tmp.centerX() + 9 * k, mid + Ui.halfCap(changePaint), changePaint);
        }
    }

    // MARK: - Focus

    /** Sets the springs' targets from the current focus (snap: no animation). */
    private void retarget(boolean snap) {
        // Only the group whose focus changed is redrawn (moving along the shelf doesn't redraw the hero or capsule).
        boolean tilesChanged = aim(tileFocus, !sheetOpen && zone == Z_SHELF ? shelfIndex : -1, snap);
        boolean statusChanged = aim(statusFocus, !sheetOpen && zone == Z_STATUS ? statusIndex : -1, snap);
        boolean drawerChanged = aim(drawerFocus, !sheetOpen && zone == Z_DRAWER ? drawerIndex : -1, snap);
        boolean heroChanged = heroFocus.target != (!sheetOpen && zone == Z_HERO ? 1 : 0);
        heroFocus.target = !sheetOpen && zone == Z_HERO ? 1 : 0;
        if (snap) heroFocus.snap(heroFocus.target);
        boolean topChanged = aim(topFocus, !sheetOpen && zone == Z_TOP ? topIndex : -1, snap);
        // For You: the selected film stays wide wherever the focus is (the row only dims its ring)
        heroChanged |= topChanged;
        if (picksOn()) {
            heroChanged = true;   // the deck's button lights up with the focus
            syncBill();
        }
        statusChanged |= topChanged;
        tilesDirty |= snap || tilesChanged;
        statusDirty |= snap || statusChanged;
        heroDirty |= snap || heroChanged;
        drawerDirty |= snap || drawerChanged;
        spoken.focusMoved();
    }

    /** Aims a group's springs (only `focused` at 1); returns true if any target changed. */
    private static boolean aim(Spring[] springs, int focused, boolean snap) {
        boolean changed = false;
        for (int i = 0; i < springs.length; i++) {
            float target = i == focused ? 1 : 0;
            changed |= springs[i].target != target;
            springs[i].target = target;
            if (snap) springs[i].snap(target);
        }
        return changed;
    }

    // MARK: - "All Apps" sheet

    private void setOthers(List<HomeApps.Item> list) {
        others = list;
        gridFocus = new Spring[list.size()];
        for (int i = 0; i < gridFocus.length; i++) gridFocus[i] = new Spring(0.3f, 0.82f, 0);
        gridLabels = null;
        gridIndex = Math.min(gridIndex, Math.max(0, list.size() - 1));
        retargetGrid(true);
        gridDirty = true;
    }

    private void openSheet() {
        sheetOpen = true;
        gridIndex = 0;
        scroll.snap(0);
        retargetGrid(true);
        retarget(false);
        sheet.target = 1;
        gridDirty = true;
    }

    private void closeSheet() {
        sheetOpen = false;
        sheet.target = 0;
        retarget(false);
    }

    private void retargetGrid(boolean snap) {
        for (int i = 0; i < gridFocus.length; i++) {
            gridFocus[i].target = sheetOpen && i == gridIndex ? 1 : 0;
            if (snap) gridFocus[i].snap(gridFocus[i].target);
        }
        int rows = Math.max(1, (others.size() + COLUMNS - 1) / COLUMNS);
        int visible = Math.min(rows, VISIBLE_ROWS);
        int r = gridIndex / COLUMNS;
        float target = scroll.target;
        if (r < target) target = r;
        else if (r > target + visible - 1) target = r - visible + 1;
        scroll.target = Math.max(0, Math.min(rows - visible, target));
        if (snap) scroll.snap(scroll.target);
        spoken.focusMoved();
    }

    private void drawSheet(Canvas c) {
        c.drawColor(0xA8000000);
        float shift = scroll.value * GRID_ROW * k;
        c.drawText(Ui.tr("Todos os Apps", "All Apps"), w / 2f, 124 * k - shift, sheetTitle);
        int n = others.size();
        if (gridLabels == null || gridLabels.length != n) {
            gridLabels = new String[n];
            for (int i = 0; i < n; i++) {
                gridLabels[i] = TextUtils.ellipsize(others.get(i).label, gridLabel, (GRID_W - 10) * k, TextUtils.TruncateAt.END).toString();
            }
        }
        float gridWidth = COLUMNS * GRID_W + (COLUMNS - 1) * GRID_GAP;
        float left = (1920 - gridWidth) / 2 * k;
        float gridTop = GRID_TOP * k;
        for (int i = 0; i < n; i++) {
            int r = i / COLUMNS, col = i % COLUMNS;
            float y = gridTop + r * GRID_ROW * k - shift;
            if (y > h || y + GRID_ROW * k < 0) continue;
            float x = left + col * (GRID_W + GRID_GAP) * k;
            gridCell.set(x, y, x + GRID_W * k, y + GRID_H * k);
            float f = gridFocus[i].value;
            drawCard(c, others.get(i).tile, gridCell, GRID_RADIUS * k, f, 0.08f);
            if (sheetOpen && i == gridIndex) focusedCell.set(cell);
            gridLabel.setColor(blend(0x99FFFFFF, 0xFFFFFFFF, Ui.clamp(f)));
            c.drawText(gridLabels[i], gridCell.centerX(), gridCell.bottom + (40 + 6 * f) * k, gridLabel);
        }
    }

    /** 16:9 sheet card. Focused (the shelf's subtle focus): it grows, with a shadow, a soft sheen and a thin border. */
    private void drawCard(Canvas c, Bitmap image, RectF base, float radius, float f, float grow) {
        float s = 1 + grow * f;
        float cx = base.centerX(), cy = base.centerY();
        cell.set(cx - base.width() * s / 2, cy - base.height() * s / 2, cx + base.width() * s / 2, cy + base.height() * s / 2);
        float r = radius * s;
        float fc = Ui.clamp(f);
        if (f > 0.01f) {
            tmp.set(cell);
            tmp.offset(0, 16 * k * f);
            shadow.setColor(Ui.alpha(0xFF000000, 0.55f * fc));
            shadows.draw(c, tmp, r, SHADOW_BLUR * k, shadow);
        }
        if (image != null) roundImage(c, image, cell, r);
        if (f > 0.01f) {
            float bh = base.height();
            if (cardSheen == null || cardSheenH != bh) {
                cardSheen = new LinearGradient(0, -bh / 2, 0, 0, 0x1AFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
                cardSheenH = bh;
            }
            c.save();
            c.translate(cx, cy);
            c.scale(s, s);
            tmp.set(-base.width() / 2, -bh / 2, base.width() / 2, bh / 2);
            sheen.setShader(cardSheen);
            sheen.setAlpha(Math.round(255 * fc));
            c.drawRoundRect(tmp, radius, radius, sheen);
            sheen.setAlpha(255);
            c.restore();
        }
        if (fc < 0.99f) {
            veil.setColor(Ui.alpha(0xFF000000, 0.08f * (1 - fc)));
            c.drawRoundRect(cell, r, r, veil);
        }
        border.setColor(0x14FFFFFF);
        c.drawRoundRect(cell, r, r, border);
        if (f > 0.01f) {
            rim.setShader(null);
            rim.setColor(Ui.alpha(0xFFFFFFFF, 0.4f * fc));
            rim.setStrokeWidth(1.5f * k);
            c.drawRoundRect(cell, r, r, rim);
            rim.setStrokeWidth(2.5f * k);
        }
    }

    // MARK: - Toasts

    void showToast(String text) {
        toasts.add(text);
        announceForAccessibility(text);
        wake();
    }

    /** Advances the toast queue; returns true while a toast fades in or out (animation). */
    private boolean tickToast(long up) {
        if (toast != null && up - toastAt > TOAST_MS) {
            toast = null;
            toastLayer.invalidate();
        }
        if (toast == null && toastPaint != null) {
            String next = toasts.poll();
            if (next != null) {
                toast = layout(next);
                toastAt = up;
            }
        }
        if (toast == null) return false;
        long age = up - toastAt;
        boolean fading = age < 350 || age > TOAST_MS - 450;
        if (fading) toastLayer.invalidate();
        return fading;
    }

    private void drawToast(Canvas c) {
        if (toast == null) return;
        float age = (SystemClock.uptimeMillis() - toastAt) / 1000f;
        float a = Math.min(Ui.clamp(age / 0.3f), Ui.clamp((TOAST_MS / 1000f - age) / 0.4f));
        if (a <= 0) return;
        float padX = 28 * k, padY = 18 * k, icon = 26 * k, iconW = Symbols.width(getContext(), "bell", icon);
        float tw = toast.getWidth() + iconW + 16 * k, th = toast.getHeight();
        float toastTop = 64 * k - (1 - a) * 16 * k;
        tmp.set((w - tw) / 2f - padX, toastTop, (w + tw) / 2f + padX, toastTop + th + 2 * padY);
        int save = c.saveLayerAlpha(tmp.left - 4, tmp.top - 4, tmp.right + 4, tmp.bottom + 4, Math.round(255 * a));
        scene.glass(c, tmp, Math.min(tmp.height() / 2, 32 * k), SMOKE, 0.55f, 0, 0, 0.02f, 1);
        Symbols.draw(getContext(), c, "bell", tmp.left + padX + iconW / 2, tmp.centerY(), icon, 0xEBFFFFFF);
        c.translate(tmp.left + padX + iconW + 16 * k, tmp.top + padY);
        toast.draw(c);
        c.restoreToCount(save);
    }

    private StaticLayout layout(String text) {
        int max = Math.round(720 * k);
        int width = (int) Math.min(max, Math.ceil(Layout.getDesiredWidth(text, toastPaint)));
        return StaticLayout.Builder.obtain(text, 0, text.length(), toastPaint, Math.max(1, width))
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build();
    }

    /** New notices from the main process (mode switches, the check after the TV boots): those from the last 24 h. */
    private void checkNotices() {
        final Context c = getContext().getApplicationContext();
        LOADER.execute(() -> {
            JSONArray list = HomeMode.state(c).optJSONArray("notices");
            if (list == null) return;
            long seen = ui.getLong("seenNotice", 0), newest = seen;
            long cutoff = System.currentTimeMillis() - 24 * 3600_000L;
            final List<String> fresh = new ArrayList<>();
            for (int i = list.length() - 1; i >= 0; i--) {   // the list comes newest first
                JSONObject o = list.optJSONObject(i);
                if (o == null) continue;
                long at = o.optLong("at");
                if (at <= seen || at < cutoff) continue;
                fresh.add(o.optString("text"));
                newest = Math.max(newest, at);
            }
            if (newest > seen) ui.edit().putLong("seenNotice", newest).apply();
            if (!fresh.isEmpty()) handler.post(() -> { for (String t : fresh) showToast(t); });
        });
    }

    // MARK: - Lists (in the background, so returning to the home screen isn't delayed)

    private void reload() {
        final Context c = getContext().getApplicationContext();
        LOADER.execute(() -> {
            final List<HomeApps.Item> s = HomeApps.shelf(c, true);
            final List<HomeApps.Item> st = statusList(c);
            final List<HomeApps.Item> d = drawerList(c);
            final List<HomeApps.Item> o = HomeApps.others(c);
            handler.post(() -> {
                setShelf(s);
                setStatusItems(st);
                setDrawerItems(d);
                if (!sheetOpen) setOthers(o);
            });
        });
    }

    // MARK: - Keys: only the arrows, OK and Back (system keys pass through to the system)

    boolean onKey(KeyEvent e) {
        wake();
        deckIdleAgain();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (reordering) return reorderKey(e, down);
        int code = e.getKeyCode();
        if (down && code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER
                && code != KeyEvent.KEYCODE_NUMPAD_ENTER) {
            holdArmed = false;      // another key while OK is held: no move mode
            handler.removeCallbacks(holdStart);
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (down) move(-1, 0);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) move(1, 0);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (down) move(0, -1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) move(0, 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                // Opens on release, and only if the press happened here: the release of an OK pressed inside another
                // app opens nothing.
                // Held on a shelf app (~0.5 s): move mode. A timer, since not every remote repeats a held key, or the
                // long-press repeat, whichever comes first; the release after a hold opens nothing.
                if (down) {
                    if (e.getRepeatCount() == 0) {
                        okDown = true;
                        okHeld = false;
                        handler.removeCallbacks(holdStart);
                        holdArmed = canReorder();
                        if (holdArmed) handler.postDelayed(holdStart, HOLD_MS);
                    } else if (okDown && holdArmed && e.isLongPress()) {
                        startReorder();
                    }
                } else {
                    holdArmed = false;
                    handler.removeCallbacks(holdStart);
                    if (okDown && !okHeld && !e.isCanceled() && spoken.keyClick()) activate();
                    okDown = okHeld = false;
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (down) {
                    if (e.getRepeatCount() == 0) backDown = true;
                } else {
                    if (backDown && !e.isCanceled()) back();
                    backDown = false;
                }
                return true;
            default:
                return false;
        }
    }

    private void back() {
        if (sheetOpen) {
            closeSheet();
        } else if (zone == Z_DRAWER || zone == WIDGETS) {
            closeDrawer();
            retarget(false);
        } else if (zone != Z_SHELF) {
            zone = Z_SHELF;
            retarget(false);
        } else {
            return;
        }
        click.move();
    }

    private void move(int dx, int dy) {
        if (sheetOpen) {
            moveGrid(dx, dy);
            return;
        }
        if (moveLight(dx, dy)) return;
        switch (zone) {
            case Z_SHELF:
                if (dx != 0) {
                    int next = Math.max(0, Math.min(shelf.size() - 1, shelfIndex + dx));
                    if (next == shelfIndex) return;
                    shelfIndex = next;
                } else if (dy < 0) {
                    if (hero != null && hero.button) {
                        zone = Z_HERO;
                    } else if (!statusItems.isEmpty()) {
                        zone = Z_STATUS;
                        statusIndex = shelf.isEmpty() ? 0 : nearest(statusRects, tileRects[shelfIndex].centerX());
                    } else {
                        return;
                    }
                } else {
                    if (drawerItems.isEmpty()) return;
                    openDrawer();
                }
                break;
            case Z_HERO:
                if (dx != 0) {
                    if (!browse(dx)) return;
                } else if (dy < 0) {
                    if (statusItems.isEmpty()) return;
                    zone = Z_STATUS;
                    statusIndex = 0;
                } else {
                    zone = Z_SHELF;
                }
                break;
            case Z_STATUS:
                if (dx != 0) {
                    int next = Math.max(0, Math.min(statusItems.size() - 1, statusIndex + dx));
                    if (next == statusIndex) return;
                    statusIndex = next;
                } else if (dy > 0) {
                    if (hero != null && hero.button) {
                        zone = Z_HERO;
                    } else {
                        zone = Z_SHELF;
                        if (!shelf.isEmpty()) shelfIndex = nearest(tileRects, statusRects[statusIndex].centerX());
                    }
                } else {
                    return;
                }
                break;
            case WIDGETS: {
                List<Integer> on = widgets();
                int at = on.indexOf(widgetIndex);
                if (dy < 0 || at < 0) {
                    zone = Z_DRAWER;
                } else if (dx != 0 && at + dx >= 0 && at + dx < on.size()) {
                    widgetIndex = on.get(at + dx);
                } else {
                    return;
                }
                break;
            }
            default:
                if (dx != 0) {
                    int next = Math.max(0, Math.min(drawerItems.size() - 1, drawerIndex + dx));
                    if (next == drawerIndex) return;
                    drawerIndex = next;
                } else if (dy < 0) {
                    closeDrawer();
                } else if (talkBack() && !widgets().isEmpty()) {
                    // Only with TalkBack: the widgets are there to be read, and this is how it gets to them.
                    zone = WIDGETS;
                    widgetIndex = widgets().get(0);
                } else {
                    return;
                }
                break;
        }
        retarget(false);
        click.move();
    }

    private static int nearest(RectF[] rects, float x) {
        int best = 0;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < rects.length; i++) {
            float d = Math.abs(rects[i].centerX() - x);
            if (d < bestDistance) {
                bestDistance = d;
                best = i;
            }
        }
        return best;
    }

    private void moveGrid(int dx, int dy) {
        int n = others.size();
        if (n == 0) return;
        int r = gridIndex / COLUMNS, col = gridIndex % COLUMNS;
        int rows = (n + COLUMNS - 1) / COLUMNS;
        int next = gridIndex;
        if (dx != 0) {
            int candidate = gridIndex + dx;
            if (candidate >= 0 && candidate < n && candidate / COLUMNS == r) next = candidate;
        } else {
            int targetRow = r + dy;
            if (targetRow >= 0 && targetRow < rows) next = Math.min(n - 1, targetRow * COLUMNS + col);
        }
        if (next == gridIndex) return;
        gridIndex = next;
        retargetGrid(false);
        click.move();
        gridDirty = true;
    }

    private void activate() {
        wake();
        if (reordering) {   // TalkBack's click while moving an app: drop it
            dropReorder();
            return;
        }
        HomeApps.Item it;
        RectF r;
        if (!sheetOpen && zone == WIDGETS) return;   // a widget is only read
        if (sheetOpen) {
            if (others.isEmpty()) return;
            it = others.get(gridIndex);
            r = focusedCell;
        } else if (zone == Z_HERO) {
            Recs.Pick p = currentPick();
            if (p == null || p.pkg == null) return;
            it = HomeApps.app(p.pkg, Recs.serviceName(p), p.link);
            r = heroButton;
        } else if (zone == Z_STATUS) {
            if (statusItems.isEmpty()) return;
            it = statusItems.get(statusIndex);
            r = statusRects[statusIndex];
        } else if (zone == Z_DRAWER) {
            if (drawerItems.isEmpty()) return;
            it = drawerItems.get(drawerIndex);
            r = drawerRects[drawerIndex];
        } else if (zone == Z_TOP) {
            if (topIndex < CATS) {
                selectTab(topIndex);
                return;
            }
            it = lightButtons.get(topIndex - CATS);
            r = topRects[topIndex];
        } else if (zone == Z_CARDS) {
            Recs.Pick p = cardIndex < cards.size() ? cards.get(cardIndex) : null;
            if (p == null) return;
            if (p.pkg == null) {
                // Not on one of the TV's services (yet): its trailer on YouTube
                click.open();
                if (!Recs.openTrailer(activity, p)) showToast(Ui.tr("Este filme ainda não tem trailer.", "No trailer for this film yet."));
                return;
            }
            it = HomeApps.app(p.pkg, Recs.serviceName(p), p.link);
            r = cardRects[cardIndex];
        } else {
            if (shelf.isEmpty()) return;
            it = shelf.get(shelfIndex);
            r = tileRects[shelfIndex];
        }
        click.open();
        if (it.kind == HomeApps.CAMERA) {
            openCameraPopup(it);
            return;
        }
        if (it.kind == HomeApps.ALL_APPS) {
            openSheet();
            return;
        }
        if (it.kind == HomeApps.INPUTS) {
            openDrawer();
            for (int i = 0; i < drawerItems.size(); i++) {
                if (drawerItems.get(i).kind == HomeApps.INPUT) {
                    drawerIndex = i;
                    break;
                }
            }
            retarget(false);
            return;
        }
        if (it.kind == HomeApps.SETTINGS) {
            openSettings(it, r);
            return;
        }
        boolean opened = HomeApps.open(activity, it, this, Math.round(r.left), Math.round(r.top),
                Math.round(r.width()), Math.round(r.height()));
        if (!opened) showToast(Ui.tr("Não deu para abrir ", "Couldn't open ") + it.label + ".");
    }

    /**
     * Settings slide in as a frosted-glass drawer over this screen: first a copy of the screen as it is now (PixelCopy
     * of the window), blurred off the main thread, then the settings open. If the copy fails they open on plain glass.
     */
    private void openSettings(HomeApps.Item it, RectF r) {
        int x = Math.round(r.left), y = Math.round(r.top), rw = Math.round(r.width()), rh = Math.round(r.height());
        shoot(() -> {
            behind = HomeApps.open(activity, it, this, x, y, rw, rh);
            if (!behind) showToast(Ui.tr("Não deu para abrir ", "Couldn't open ") + it.label + ".");
        });
    }

    /** The settings drawer's glass: a picture of this screen, blurred. `done` runs in any case. */
    void shoot(Runnable done) {
        boolean dark = night >= 0.5f;
        try {
            View root = activity.getWindow().getDecorView();
            // A quarter-size copy: PixelCopy scales it on the GPU, and the blur has a sixteenth of the pixels to go through
            Bitmap shot = Bitmap.createBitmap(Math.max(1, root.getWidth() / 4), Math.max(1, root.getHeight() / 4), Bitmap.Config.ARGB_8888);
            android.view.PixelCopy.request(activity.getWindow(), shot, result -> {
                if (result != android.view.PixelCopy.SUCCESS) {
                    shot.recycle();
                    done.run();
                    return;
                }
                new Thread(() -> {
                    try {
                        SettingsActivity.setBackdrop(shot, dark);
                    } catch (Exception e) {
                        AppLog.w("settings glass: " + e);
                    }
                    shot.recycle();
                    handler.post(done);
                }, "settings-glass").start();
            }, handler);
        } catch (Exception e) {
            AppLog.w("settings glass: " + e);
            done.run();
        }
    }

    // MARK: - Moving apps on the shelf

    private boolean canReorder() {
        if (sheetOpen || zone != Z_SHELF || shelfIndex >= shelf.size() || shelf.size() < 2) return false;
        HomeApps.Item it = shelf.get(shelfIndex);
        return it.kind == HomeApps.APP && it.pkg != null;
    }

    private void startReorder() {
        handler.removeCallbacks(holdStart);
        holdArmed = false;
        if (reordering || !canReorder()) return;
        wake();
        reordering = reorderAnim = okHeld = true;
        reorderOrigin = new ArrayList<>(shelf);
        liftIndex = shelfIndex;
        reorderAt = SystemClock.uptimeMillis();
        moveLift.target = 1;
        click.open();
        showToast(Ui.tr("← → para mover · OK para soltar · Voltar para cancelar",
                "← → to move · OK to drop · Back to cancel"));
        retarget(false);    // TalkBack reads "Moving <app>, position i of n"
    }

    /** Keys while moving an app: nothing else on the home screen gets them (system keys still go to the system). */
    private boolean reorderKey(KeyEvent e, boolean down) {
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) shiftReorder(e.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                // The press that lifted the app is still held: its repeats and release do nothing; a new press drops it.
                if (down && e.getRepeatCount() == 0) {
                    okDown = okHeld = false;
                    dropReorder();
                } else if (!down) {
                    okDown = okHeld = false;
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (down) {
                    if (e.getRepeatCount() == 0) backDown = true;
                } else {
                    if (backDown && !e.isCanceled()) {
                        cancelReorder(false);
                        click.move();
                    }
                    backDown = false;
                }
                return true;
            default:
                return false;
        }
    }

    /** Swaps the lifted app with its neighbor; both slide from where they are to their new slots. */
    private void shiftReorder(int dx) {
        int i = shelfIndex, j = i + dx;
        if (j < 0 || j >= shelf.size() || shelf.get(j).kind == HomeApps.CAMERA) return;   // the camera stays last
        HomeApps.Item it = shelf.get(i);
        shelf.set(i, shelf.get(j));
        shelf.set(j, it);
        Spring f = tileFocus[i];
        tileFocus[i] = tileFocus[j];
        tileFocus[j] = f;
        Spring s = tileSlide[i];
        tileSlide[i] = tileSlide[j];
        tileSlide[j] = s;
        float d = tileRects[i].left - tileRects[j].left;
        tileSlide[j].value += d;
        tileSlide[i].value -= d;
        if (tileShaders.length == shelf.size()) {
            LinearGradient g = tileShaders[i];
            tileShaders[i] = tileShaders[j];
            tileShaders[j] = g;
        }
        shelfIndex = liftIndex = j;
        reorderAnim = true;
        wake();
        retarget(false);
        click.move();
    }

    /** OK: drops the app where it is and saves the shelf's new order. */
    private void dropReorder() {
        if (!reordering) return;
        reordering = false;
        moveLift.target = 0;
        boolean changed = false;
        for (int i = 0; i < shelf.size() && !changed; i++) changed = shelf.get(i) != reorderOrigin.get(i);
        reorderOrigin = null;
        click.open();
        retarget(false);
        if (!changed) return;
        final List<String> order = new ArrayList<>();
        for (HomeApps.Item it : shelf) if (it.kind == HomeApps.APP && it.pkg != null) order.add(it.pkg);
        final Context c = getContext().getApplicationContext();
        LOADER.execute(() -> {
            // The saved list may hold more than the shelf shows (apps not installed, past the limit): the shown ones
            // take their new order in the same slots, the others stay where they were.
            List<String> all = HomeApps.shelfPackages(c), out = new ArrayList<>(all);
            int next = 0;
            for (int s = 0; s < out.size() && next < order.size(); s++) {
                if (order.contains(out.get(s))) out.set(s, order.get(next++));
            }
            if (next < order.size()) {
                out = new ArrayList<>(order);
                for (String p : all) if (!order.contains(p)) out.add(p);
            }
            final List<String> save = out;
            handler.post(() -> Prefs.setShelf(save));
        });
    }

    /** Back, or leaving the home screen: the original order comes back (sliding, unless `snap`). */
    private void cancelReorder(boolean snap) {
        if (!reordering && !reorderAnim) return;
        if (reordering) {
            reordering = false;
            moveLift.target = 0;
            int n = shelf.size();
            if (reorderOrigin != null && reorderOrigin.size() == n) {
                HomeApps.Item lifted = shelf.get(shelfIndex);
                Spring[] focus = new Spring[n], slide = new Spring[n];
                LinearGradient[] shaders = tileShaders.length == n ? new LinearGradient[n] : tileShaders;
                for (int a = 0; a < n; a++) {
                    int b = shelf.indexOf(reorderOrigin.get(a));
                    focus[a] = tileFocus[b];
                    slide[a] = tileSlide[b];
                    slide[a].value += tileRects[b].left - tileRects[a].left;
                    if (shaders != tileShaders) shaders[a] = tileShaders[b];
                }
                shelf = reorderOrigin;
                tileFocus = focus;
                tileSlide = slide;
                tileShaders = shaders;
                shelfIndex = liftIndex = shelf.indexOf(lifted);
            }
            reorderOrigin = null;
            retarget(snap);
        }
        if (snap) {
            moveLift.snap(0);
            for (Spring s : tileSlide) s.snap(0);
            wiggle = 0;
            liftIndex = -1;
            reorderAnim = false;
            tilesDirty = true;
        } else {
            wake();
        }
    }

    /** One frame of the move: the slides, the lift and the wiggle. Returns true while any of them moves. */
    private boolean stepReorder(float dt, long up) {
        boolean moving = step(tileSlide, dt) | moveLift.step(dt);
        if (reordering || moveLift.value > 0.001f) {
            wiggle = WIGGLE_DEG * (float) Math.sin((up - reorderAt) * (2 * Math.PI / WIGGLE_MS));
            moving = true;
        } else {
            wiggle = 0;
        }
        reorderAnim = moving;
        return moving;
    }

    // MARK: - TalkBack: every reachable item as a virtual node (Spoken). Id = group * 1000 + index + 1.

    /** The drawer's weather (0) and quotes (1) cards: read by TalkBack, never focused by the remote. */
    private static final int GRID = 9, WIDGETS = 8;

    private static int a11yId(int group, int index) {
        return group * 1000 + index + 1;
    }

    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return spoken;
    }

    private void a11yItems(List<Integer> out) {
        if (sheetOpen) {
            for (int i = 0; i < others.size(); i++) out.add(a11yId(GRID, i));
            return;
        }
        for (int i = picksOn() ? 0 : CATS; i < CATS + lightButtons.size(); i++) out.add(a11yId(Z_TOP, i));
        for (int i = 0; i < cards.size(); i++) out.add(a11yId(Z_CARDS, i));
        for (int i = 0; i < shelf.size(); i++) out.add(a11yId(Z_SHELF, i));
        for (int i = 0; i < drawerItems.size(); i++) out.add(a11yId(Z_DRAWER, i));
        if (drawerOpen && Prefs.weather()) out.add(a11yId(WIDGETS, 0));
        if (drawerOpen && Prefs.quotes() && HomeData.active().length > 0) out.add(a11yId(WIDGETS, 1));
    }

    private String a11yText(int id) {
        int group = (id - 1) / 1000, i = (id - 1) % 1000;
        switch (group) {
            case GRID:
                if (i >= others.size()) return "";
                return label(others, i) + ", " + (i + 1) + Ui.tr(" de ", " of ") + others.size();
            case Z_TOP:
                if (i >= CATS) return label(lightButtons, i - CATS);
                return tabs()[i] + Ui.tr(", aba ", ", tab ") + (i + 1) + Ui.tr(" de ", " of ") + CATS;
            case Z_CARDS: return i < cards.size() ? pickText(cards.get(i)) : "";
            case Z_SHELF:
                if (reordering && i == shelfIndex) {
                    return Ui.tr("Movendo ", "Moving ") + label(shelf, i)
                            + Ui.tr(", posição ", ", position ") + (i + 1) + Ui.tr(" de ", " of ") + shelf.size();
                }
                return label(shelf, i);
            case Z_DRAWER: return label(drawerItems, i);
            case WIDGETS: return i == 0 ? weatherText() : quotesText();
            default: return "";
        }
    }

    /**
     * Where the item is now. Items off screen (the closed drawer, the sheet's hidden rows, the top while the drawer is
     * open) get a thin strip at that edge, so TalkBack's arrows can still reach them; going there brings them in.
     */
    private boolean a11yBounds(int id, Rect out) {
        int group = (id - 1) / 1000, i = (id - 1) % 1000;
        float dy;
        switch (group) {
            case GRID: {
                if (!sheetOpen || i >= others.size()) return false;
                float gridWidth = COLUMNS * GRID_W + (COLUMNS - 1) * GRID_GAP;
                float x = ((1920 - gridWidth) / 2 + (i % COLUMNS) * (GRID_W + GRID_GAP)) * k;
                float y = (GRID_TOP + (i / COLUMNS - scroll.target) * GRID_ROW) * k;
                a11yRect.set(x, y, x + GRID_W * k, y + GRID_H * k);
                dy = 0;
                break;
            }
            case Z_TOP:
                if (i >= CATS + lightButtons.size()) return false;
                a11yRect.set(topRects[i]);
                dy = (i < CATS ? heroLayer : status).getTranslationY();
                break;
            case Z_CARDS:
                if (i >= cards.size()) return false;
                a11yRect.set(cardRects[i]);
                dy = heroLayer.getTranslationY();
                break;
            case Z_SHELF:
                if (i >= tileRects.length) return false;
                a11yRect.set(tileRects[i]);
                dy = tiles.getTranslationY();
                break;
            case Z_DRAWER:
                if (i >= drawerRects.length) return false;
                a11yRect.set(drawerRects[i]);
                dy = drawerOpen ? 0 : h;
                break;
            case WIDGETS:
                if (!drawerOpen) return false;
                a11yRect.set(i == 0 ? weatherCard : quotesCard);
                dy = 0;
                break;
            default:
                return false;
        }
        a11yRect.offset(0, dy);
        float edge = 24 * k;
        if (a11yRect.top >= h - edge) a11yRect.set(a11yRect.left, h - edge, a11yRect.right, h);
        else if (a11yRect.bottom <= edge) a11yRect.set(a11yRect.left, 0, a11yRect.right, edge);
        a11yRect.round(out);
        return out.width() > 0 && out.height() > 0;
    }

    private int a11yFocused() {
        if (sheetOpen) return others.isEmpty() ? -1 : a11yId(GRID, gridIndex);
        switch (zone) {
            case Z_TOP: return a11yId(Z_TOP, topIndex);
            case Z_CARDS: return cardIndex < cards.size() ? a11yId(Z_CARDS, cardIndex) : -1;
            case Z_SHELF: return shelf.isEmpty() ? -1 : a11yId(Z_SHELF, shelfIndex);
            case Z_DRAWER: return drawerItems.isEmpty() ? -1 : a11yId(Z_DRAWER, drawerIndex);
            case WIDGETS: return a11yId(WIDGETS, widgetIndex);
            default: return -1;
        }
    }

    /** The drawer's widgets that are on (0 weather, 1 quotes), with the drawer open. */
    private List<Integer> widgets() {
        List<Integer> out = new ArrayList<>();
        if (!drawerOpen) return out;
        if (Prefs.weather()) out.add(0);
        if (Prefs.quotes() && HomeData.active().length > 0) out.add(1);
        return out;
    }

    /** A spoken-feedback service (TalkBack) is on. */
    private boolean talkBack() {
        AccessibilityManager am = (AccessibilityManager) getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        return am != null && am.isEnabled()
                && !am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isEmpty();
    }

    /** TalkBack moved to an item: the remote's focus goes there (opening or closing the drawer on the way). */
    private void a11yFocus(int id) {
        wake();
        int group = (id - 1) / 1000, i = (id - 1) % 1000;
        if (group == GRID) {
            if (!sheetOpen || i >= others.size()) return;
            gridIndex = i;
            retargetGrid(false);
            gridDirty = true;
            click.move();
            return;
        }
        if (sheetOpen || reordering) return;
        switch (group) {
            case Z_DRAWER:
                if (i >= drawerItems.size()) return;
                if (!drawerOpen) openDrawer();
                drawerIndex = i;
                break;
            case WIDGETS:
                if (!widgets().contains(i)) return;
                widgetIndex = i;
                break;
            case Z_TOP:
                if (i >= CATS + lightButtons.size() || (i < CATS && !picksOn())) return;
                if (drawerOpen) closeDrawer();
                topIndex = i;
                if (i < CATS) selectTab(i);
                break;
            case Z_CARDS:
                if (i >= cards.size()) return;
                if (drawerOpen) closeDrawer();
                cardIndex = i;
                break;
            case Z_SHELF:
                if (i >= shelf.size()) return;
                if (drawerOpen) closeDrawer();
                shelfIndex = i;
                break;
            default:
                return;
        }
        zone = group;
        retarget(false);
        click.move();
    }

    private static String label(List<HomeApps.Item> list, int i) {
        return i >= 0 && i < list.size() && list.get(i).label != null ? list.get(i).label : "";
    }

    /** A recommendation: title, details and the app that plays it. */
    private static String pickText(Recs.Pick p) {
        if (p == null) return "";
        StringBuilder s = new StringBuilder(p.title == null ? "" : p.title);
        if (p.meta != null && !p.meta.isEmpty()) s.append(", ").append(p.meta);
        if (p.info != null && !p.info.isEmpty()) s.append(", ").append(p.year).append(", ").append(p.info);
        if (p.pkg == null && p.trailer != null) s.append(Ui.tr(". OK abre o trailer", ". OK opens the trailer"));
        String app = Recs.serviceName(p);
        if (app != null && !app.isEmpty()) s.append(". App: ").append(app);
        return s.toString();
    }

    /** The weather card as TalkBack reads it: what it shows, in the same words and units. */
    private String weatherText() {
        StringBuilder s = new StringBuilder(Prefs.city().isEmpty() ? Ui.tr("Clima", "Weather") : Prefs.city());
        HomeData.Weather wx = data.weather;
        if (Double.isNaN(wx.temp)) return s.append(". ").append(Ui.tr("Sem dados do clima agora.", "No weather data right now.")).toString();
        s.append(". ").append(HomeData.degrees(wx.temp)).append(", ").append(HomeData.condition(wx.code, wx.isDay))
                .append(Ui.tr(". Máxima ", ". High ")).append(HomeData.degrees(wx.max))
                .append(Ui.tr(", mínima ", ", low ")).append(HomeData.degrees(wx.min)).append('.');
        int hours = Math.min(6, wx.hours.size());
        if (hours > 0) s.append(Ui.tr(" Próximas horas: ", " Next hours: "));
        for (int i = 0; i < hours; i++) {
            s.append(HomeData.hour(wx.hours.get(i))).append(' ').append(HomeData.degrees(wx.hourTemp.get(i))).append(i < hours - 1 ? ", " : ".");
        }
        if (wx.sunrise != 0) s.append(Ui.tr(" Nascer do sol ", " Sunrise ")).append(Ui.time(wx.sunrise)).append('.');
        if (wx.sunset != 0) s.append(Ui.tr(" Pôr do sol ", " Sunset ")).append(Ui.time(wx.sunset)).append('.');
        return s.toString();
    }

    /** The quotes card as TalkBack reads it: each coin with its price and 24 h change. */
    private String quotesText() {
        StringBuilder s = new StringBuilder(Ui.tr("Cotações", "Crypto"));
        String stale = HomeData.staleness(data.pricesAt, HomeData.pricesEvery());
        s.append(", ").append(stale.isEmpty() ? Ui.tr("variação em 24 h", "24h change") : Ui.tr("de ", "") + stale).append('.');
        for (int i : HomeData.active()) {
            s.append(' ').append(HomeData.coinName(i)).append(' ').append(HomeData.brl(data.prices[i]));
            if (!Double.isNaN(data.changes[i])) s.append(", ").append(HomeData.change(data.changes[i]));
            s.append('.');
        }
        return s.toString();
    }

    // MARK: - Light design: title, tabs, cards and icon-only buttons

    private void layoutLight() {
        if (lTab == null) return;
        float b = L_BUTTON * k, right = CONTENT_R * k, cy = L_BUTTON_CY * k;
        for (int i = lightButtons.size() - 1; i >= 0; i--) {
            topRects[CATS + i].set(right - b, cy - b / 2, right, cy + b / 2);
            right -= b + L_BUTTON_GAP * k;
        }
        // For You's categories in one glass pill, level with the buttons: 8 of padding, the names 26 past each side
        float pad = FY_CAT_PAD * k, ph = FY_PILL_H * k, ch = FY_CAT_H * k;
        float x = MARGIN * k + 8 * k;
        for (int i = 0; i < CATS; i++) {
            float tw = fyCat.measureText(tabs()[i]);
            topRects[i].set(x, cy - ch / 2, x + tw + 2 * pad, cy + ch / 2);
            x = topRects[i].right + 4 * k;
        }
        catPill.set(MARGIN * k, cy - ph / 2, x - 4 * k + 8 * k, cy + ph / 2);
        catSlide.snap(topRects[tab].centerX() / k);
        catSlideW.snap(topRects[tab].width() / k);
        layoutBill();
        heroDirty = statusDirty = true;
    }

    /** The films of the current category (Recs.movies) and the billboard of the selected one. */
    private void updateCards() {
        if (picksOn()) {
            List<Recs.Pick> list = recs.movies(tab);
            if (list.size() > ROW_MAX) list = new ArrayList<>(list.subList(0, ROW_MAX));
            if (!samePicks(list, cards)) {
                cardIndex = cards.isEmpty() ? 0 : Math.min(cardIndex, Math.max(0, list.size() - 1));
                if (zone == Z_CARDS && list.isEmpty()) {
                    zone = Z_SHELF;
                    retarget(false);
                }
            }
            cards = list;   // the same films may come back with their details: keep the newest
            for (int i = 0; i < Math.min(cards.size(), ROW_MAX); i++) {
                recs.smallPoster(cards.get(i));
                cardRects[i].set(MARGIN * k, FY_DECK_TOP * k, (MARGIN + FY_DECK_W) * k, (FY_DECK_TOP + FY_DECK_H) * k);   // TalkBack: the deck
            }
            syncBill();
            heroDirty = statusDirty = true;
            spoken.focusMoved();
            return;
        }
        // No picks shown (no key, or the sky wallpapers): no cards either, so ↑ from the shelf goes straight to the buttons
        List<Recs.Pick> list = new ArrayList<>();
        if (!samePicks(list, cards)) {
            cards = list;
            cardIndex = 0;
            if (zone == Z_CARDS) {
                zone = Z_SHELF;
                retarget(false);
            }
        }
        showBackdrop(null);
        heroDirty = true;
        spoken.focusMoved();    // new picks under the focused card
    }

    private void selectTab(int index) {
        if (index == tab) return;
        tab = index;
        cardIndex = 0;
        cards = new ArrayList<>();   // the new category's films slide in
        catSlide.target = topRects[tab].centerX() / k;
        catSlideW.target = topRects[tab].width() / k;
        layoutBill();
        updateCards();
        retarget(false);
        heroDirty = true;
    }

    /**
     * Background: the first card's photo, heavily blurred and almost white; without it, a light gradient. At night, the
     * same photo almost black (or a dark gradient), drawn on top during the transition.
     */
    /** The live scene; on the way back, under a still of it that fades out once its images have loaded. */
    private void drawScene(Canvas c, long up) {
        boolean cover = lastLook.on() && c.isHardwareAccelerated();
        if (cover) inkSky.whole = true;   // the still fades out over it, instead of the art fading in
        drawLive(c, up);
        if (!cover) return;
        inkSky.whole = false;
        if (inkSky.arrived >= 1 || inkSky.arrived == 0 && up - resumedAt > 8000) lastLook.drop();   // it's here, or it won't come
        else lastLook.draw(c, screen, 1 - inkSky.arrived);
    }

    /** The still of the scene is only good for the same scenery, light and weather. */
    private void checkLastLook() {
        if (lastLook.on() && !(inkOn() && lastLook.fits(Prefs.art(), inkSky.glassColor(skyCode(), inkHour())))) lastLook.drop();
    }

    /** The live scene over the whole screen: at skyScale, through its layer (straight on the canvas for GlassTone). */
    private void drawLive(Canvas c, long up) {
        if (skyScale == 1) {
            inkSky.draw(c, skyCode(), inkHour(), up, skyParallax, Prefs.wallpaperMotion());
            return;
        }
        c.save();
        c.scale(1 / skyScale, 1 / skyScale);
        if (c.isHardwareAccelerated()) {
            int lw = Math.round(w * skyScale), lh = Math.round(h * skyScale);
            if (!skyReuse || !skyLayerOn) {
                skyLayer.setPosition(0, 0, lw, lh);
                skyLayer.setUseCompositingLayer(true, null);
                Canvas rc = skyLayer.beginRecording(lw, lh);
                try {
                    inkSky.draw(rc, skyCode(), inkHour(), up, skyParallax, Prefs.wallpaperMotion());
                } finally {
                    skyLayer.endRecording();
                }
                skyLayerOn = true;
            }
            skyReuse = false;
            skyLayer.draw(c);
        } else {
            inkSky.draw(c, skyCode(), inkHour(), up, skyParallax, Prefs.wallpaperMotion());
        }
        c.restore();
    }

    /** Where the scene's sun or moon is on screen. False: there is none. */
    private boolean sceneLight() {
        if (!inkOn() || !inkSky.light(lightAt)) return false;
        lightAt[0] /= skyScale;
        lightAt[1] /= skyScale;
        return true;
    }

    private void drawLightSky(Canvas c) {
        long up = SystemClock.uptimeMillis();
        if (liteOn()) {
            drawAurora(c);
            return;
        }
        if (picksOn()) {
            drawBillboard(c, up);
            return;
        }
        if (skyOn()) {
            if (skyNight < 0) skyNight = skyIsNight() ? 1 : 0;
            if (inkOn()) drawScene(c, up);
            else weatherSky.draw(c, skyCode(), skyNight, up, skyParallax, Prefs.wallpaperMotion());
            // Drawer open: the same lighter (day) or darker (night) veil as over the photos.
            float veil = skyVeilOff ? 0 : skyVeil();
            if (veil > 0.002f) {
                fill.setShader(null);
                fill.setColor(Ui.alpha(blend(0xFFFFFFFF, 0xFF000000, drawerDark()), veil));
                c.drawRect(screen, fill);
            }
            return;
        }
        float e = bgFadeAt == 0 ? 1 : fadeEase(bgFadeAt, up);
        boolean fading = bgFadeAt != 0;
        // Drawer open: the background lightens (by day) or darkens (at night), as a filter on the drawing itself.
        android.graphics.ColorFilter v = veil(tone(0.32f, 0.42f) * Ui.clamp(drawer.value), blend(0xFFFFFFFF, 0xFF000000, night));
        if (bgTo == null || (fading && bgFrom == null)) {
            if (lightGradient == null) lightGradient = new LinearGradient(0, 0, 0, h, 0xFFF5F5F7, 0xFFE2E2E7, Shader.TileMode.CLAMP);
            if (nightGradient == null) nightGradient = new LinearGradient(0, 0, 0, h, 0xFF1C1C1E, 0xFF0B0B0D, Shader.TileMode.CLAMP);
            fill.setColorFilter(v);
            fill.setColor(0xFF000000);
            if (night < 0.999f) {
                fill.setShader(lightGradient);
                c.drawRect(screen, fill);
            }
            if (night > 0.001f) {
                fill.setShader(nightGradient);
                fill.setAlpha(Math.round(255 * night));
                c.drawRect(screen, fill);
                fill.setAlpha(255);
            }
            fill.setShader(null);
            fill.setColorFilter(null);
        }
        imagePaint.setColorFilter(v);
        if (fading && bgFrom != null) drawLightImage(c, bgFrom, bgTo == null ? 1 - e : 1);
        if (bgTo != null) drawLightImage(c, bgTo, fading ? e : 1);
        imagePaint.setColorFilter(null);
    }

    private void drawLightImage(Canvas c, Backdrop b, float alpha) {
        if (night < 0.999f || b.nightImage == null) drawImage(c, b.lightImage, alpha);
        if (night > 0.001f) drawImage(c, b.nightImage, alpha * night);
    }

    private void drawLightTop(Canvas c) {
        applyTone();
        if (liteOn()) {
            drawLiteClock(c);
            return;
        }
        if (!picksOn()) {
            // Top left, level with the corner buttons, at the text size from Settings → Appearance (it scales from
            // that corner): the sky stays open above the shelf.
            group = G_CLOCK;
            drawClockCards(c);
            group = G_NONE;
            return;   // the rates are drawn with the shelf (drawPlatter): this layer ends above it
        }
        drawForYou(c);
    }

    /** For You (categories, billboard and the row of films): the Movie wallpaper, with a TMDB key. */
    private boolean picksOn() {
        return Recs.hasKey(getContext()) && Prefs.wallpaper().equals("photos");
    }

    /** Lays the cards out again when anything they show changes (text, weather, prayer, text size, language, size). */
    private void cardsLayout() {
        long now = System.currentTimeMillis();
        HomeData.Weather wx = data.weather;
        boolean weather = Prefs.weather() && !Double.isNaN(wx.temp);
        boolean prayers = Prefs.prayerTimes() && refreshPrayers();
        long prayerAt = prayers ? prayerMinute : -1;
        if (cK == k && cPrefs == Prefs.version && cLang == Ui.language && cClock == clockText && cGreet == greetText
                && cWeatherAt == data.weatherAt && cPrayerMinute == prayerAt) return;
        cK = k;
        cPrefs = Prefs.version;
        cLang = Ui.language;
        cClock = clockText;
        cGreet = greetText;
        cWeatherAt = data.weatherAt;
        cPrayerMinute = prayerAt;
        // Two weights: light for every number (time, degrees, day), medium for every word
        if (pPill == null) {
            pPill = Ui.text(Ui.medium, 28, 0xFFFFFFFF);
            pTime = Ui.numbers(Ui.light, 216, 0xFFFFFFFF);
            pTemp = Ui.numbers(Ui.light, 80, 0xFFFFFFFF);
            pNum = Ui.numbers(Ui.light, 80, 0xFFFFFFFF);
            pCond = Ui.text(Ui.medium, 24, 0xFFFFFFFF);
            pDay = Ui.text(Ui.medium, 24, 0xFFFFFFFF);
            pSoft = Ui.text(Ui.medium, 23, 0xFFFFFFFF);
        }
        // Everything scales with Settings → Appearance → Text size, from the top left corner
        float u = cU = k * Prefs.textScale();
        pPill.setTextSize(28 * u);
        pTime.setTextSize(216 * u);
        pTemp.setTextSize(80 * u);
        pNum.setTextSize(80 * u);
        pCond.setTextSize(26 * u);
        pDay.setTextSize(26 * u);
        pSoft.setTextSize(23 * u);
        float ox = MARGIN * k, oy = (L_BUTTON_CY - 36) * k;   // the pill's middle is level with the corner buttons'
        float gap = 20 * u, waveW = 32 * u;

        cFlip = Prefs.flipClock();
        if (cFlip) {
            flipLayout(now, wx, weather, prayers, ox, oy, gap, waveW);
            return;
        }

        // What each card needs, before they are lined up to one width
        cPillText = greetText;
        float pillW = 28 * u + pPill.measureText(cPillText) + 12 * u + waveW + 28 * u;
        float lb = Ui.leftBearing(pTime, clockText), timeInk = pTime.measureText(clockText) - lb;
        float timeW = 48 * u + timeInk + 48 * u;

        float wxW = 0, iconH = 88 * u;
        cWxPin = 0;
        if (weather) {
            String city = Prefs.city().isEmpty() ? Config.CITY : Prefs.city();
            cTempText = HomeData.degrees(wx.temp);
            cCondText = HomeData.condition(wx.code, wx.isDay);
            cHlText = (city.isEmpty() ? "" : city + "     ")
                    + (Ui.indo ? "Maks " : Ui.en ? "H " : "Máx. ") + HomeData.degrees(wx.max) + "  "
                    + (Ui.indo ? "Min " : Ui.en ? "L " : "Mín. ") + HomeData.degrees(wx.min);
            cSymbol = Symbols.weather(wx.code, wx.isDay);
            cSymSize = iconH;
            float pin = city.isEmpty() ? 0 : 23 * u + 10 * u;
            float text = Math.max(pTemp.measureText(cTempText), Math.max(pCond.measureText(cCondText), pin + pSoft.measureText(cHlText)));
            wxW = 34 * u + text + 18 * u + iconH * WeatherIcons.ASPECT + 30 * u;
            cWxPin = pin;
        }

        cNumText = String.valueOf(java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH));
        cDayText = Ui.dayMonth(now);
        cNoteText = prayers ? prayerLine : "";
        cNoteSym = prayers ? Symbols.width(getContext(), "bedtime", 23 * u) + 10 * u : 0;
        float dateW = 34 * u + Math.max(pNum.measureText(cNumText), Math.max(pDay.measureText(cDayText), cNoteSym + pSoft.measureText(cNoteText))) + 34 * u;

        // One width for the whole block: the widest of the pill, the clock, and the weather and date side by side
        float rowW = weather ? wxW + gap + dateW : dateW;
        float width = Math.max(pillW, Math.max(timeW, rowW));
        // A wider block shares its extra space between the weather and the date, 5 to 4 (as in the design)
        float extra = width - rowW;
        if (weather) {
            wxW += extra * 5 / 9;
            dateW += extra * 4 / 9;
        } else {
            dateW += extra;
        }

        cPill.set(ox, oy, ox + width, oy + 72 * u);
        cPillTextX = cPill.centerX() - (pPill.measureText(cPillText) + 12 * u + waveW) / 2;
        cPillBase = cPill.centerY() + Ui.halfCap(pPill);
        cWaveX = cPillTextX + pPill.measureText(cPillText) + 12 * u;

        float top = cPill.bottom + gap;
        cTime.set(ox, top, ox + width, top + 264 * u);
        cTimeX = cTime.centerX() - timeInk / 2 - lb;
        cTimeBase = cTime.centerY() + Ui.halfCap(pTime);

        float rowTop = cTime.bottom + gap, rowBottom = rowTop + 200 * u, x = ox;
        if (weather) {
            cWx.set(x, rowTop, x + wxW, rowBottom);
            cWxX = x + 34 * u;
            cTempBase = rowTop + 28 * u + Ui.cap(pTemp);
            cCondBase = cTempBase + 46 * u;
            cHlBase = rowBottom - 30 * u;
            cSymX = cWx.right - 30 * u - iconH * WeatherIcons.ASPECT / 2;
            cSymY = cWx.centerY();
            x = cWx.right + gap;
        } else {
            cWx.setEmpty();
        }
        cDate.set(x, rowTop, x + dateW, rowBottom);
        cDateX = x + 34 * u;
        cNumBase = rowTop + 28 * u + Ui.cap(pNum);
        cDayBase = cNumBase + 46 * u;
        cNoteBase = rowBottom - 30 * u;
    }

    /** The flip clock (Clock style): the greeting pill, the cards on their panel, and a strip with the city and the next prayer. */
    private void flipLayout(long now, HomeData.Weather wx, boolean weather, boolean prayers, float ox, float oy, float gap, float waveW) {
        float u = cU, width = FlipClock.WIDTH * u;
        cPillText = greetText;
        float text = pPill.measureText(cPillText);
        cPill.set(ox, oy, ox + Math.max(width, text + waveW + 68 * u), oy + 72 * u);
        cPillTextX = cPill.centerX() - (text + 12 * u + waveW) / 2;
        cPillBase = cPill.centerY() + Ui.halfCap(pPill);
        cWaveX = cPillTextX + text + 12 * u;

        flip.layout(u, ox, cPill.bottom + gap);
        flip.time(clockText, SystemClock.uptimeMillis(), Prefs.wallpaperMotion());
        cSymbol = weather ? Symbols.weather(wx.code, wx.isDay) : "";
        flip.text(Ui.shortDate(now), weather ? HomeData.condition(wx.code, wx.isDay) : "", weather ? HomeData.degrees(wx.temp) : "",
                weather ? HomeData.degrees(wx.max) + "/" + HomeData.degrees(wx.min) : "");

        cCityText = !weather ? "" : Prefs.city().isEmpty() ? Config.CITY : Prefs.city();
        cNoteText = prayers ? prayerLine : "";
        cNoteSym = prayers ? Symbols.width(getContext(), "bedtime", 23 * u) + 10 * u : 0;
        cWxPin = cCityText.isEmpty() ? 0 : 33 * u;
        if (cCityText.isEmpty() && cNoteText.isEmpty()) {
            cStrip.setEmpty();
            return;
        }
        // Both on one line: a long city's name is cut
        float room = width - 56 * u - cWxPin - (prayers ? cNoteSym + pSoft.measureText(cNoteText) + 30 * u : 0);
        if (pSoft.measureText(cCityText) > room) {
            int n = pSoft.breakText(cCityText, true, Math.max(0, room - pSoft.measureText("…")), null);
            cCityText = cCityText.substring(0, n).trim() + "…";
        }
        cStrip.set(ox, flip.panel.bottom + gap, ox + width, flip.panel.bottom + gap + 60 * u);
        cStripBase = cStrip.centerY() + Ui.halfCap(pSoft);
    }

    private void drawFlipClock(Canvas c) {
        float u = cU;
        int ink = tone(L_INK, 0xFFFFFFFF);
        glassCard(c, flip.panel, FlipClock.PANEL_RADIUS * u);
        shadow.setColor(0x59000000);
        flipShadow(c, flip.hour, FlipClock.RADIUS * u);
        flipShadow(c, flip.minute, FlipClock.RADIUS * u);
        flip.draw(c, SystemClock.uptimeMillis(), ink);
        if (!cSymbol.isEmpty() && !WeatherIcons.draw(getContext(), c, cSymbol, flip.iconX, flip.iconY, flip.iconSize)) {
            Symbols.draw(getContext(), c, cSymbol, flip.iconX, flip.iconY + 30 * u, 90 * u, ink);
        }
        if (cStrip.isEmpty()) return;
        glassCard(c, cStrip, cStrip.height() / 2);
        pSoft.setColor(ink);
        float mid = cStripBase - Ui.halfCap(pSoft);
        if (cWxPin > 0) {
            WeatherIcons.pin(getContext(), c, cStrip.left + 39 * u, mid, 23 * u, ink);
            c.drawText(cCityText, cStrip.left + 28 * u + cWxPin, cStripBase, pSoft);
        }
        if (!cNoteText.isEmpty()) {
            float x = cStrip.right - 28 * u - pSoft.measureText(cNoteText);
            Symbols.draw(getContext(), c, "bedtime", x - cNoteSym + (cNoteSym - 10 * u) / 2, mid, 23 * u, ink);
            c.drawText(cNoteText, x, cStripBase, pSoft);
        }
    }

    private void flipShadow(Canvas c, RectF r, float radius) {
        tmp.set(r);
        tmp.offset(0, 8 * cU);
        shadows.draw(c, tmp, radius, SHADOW_BLUR * k, shadow);
    }

    /** The clock layout: the greeting pill, the clock card, and the weather and date cards, on the shelf's glass. */
    private void drawClockCards(Canvas c) {
        cardsLayout();
        float u = cU;
        glassCard(c, cPill, cPill.height() / 2);
        if (!cFlip) glassCard(c, cTime, 44 * u);
        if (cFlip) drawFlipClock(c);
        else if (!cWx.isEmpty()) glassCard(c, cWx, 40 * u);
        if (!cFlip) glassCard(c, cDate, 40 * u);

        int fg = tone(L_INK, 0xFFFFFFFF), soft = tone(L_DIM, 0xC2FFFFFF);
        pPill.setColor(fg);
        c.drawText(cPillText, cPillTextX, cPillBase, pPill);
        // The hand, in the text's color, turns about its wrist (bottom left of the icon)
        float hs = 32 * u, hcx = cWaveX + hs / 2, hcy = cPillBase - Ui.halfCap(pPill);
        c.save();
        c.rotate(Ui.waveAngle(SystemClock.uptimeMillis() - waveAt), hcx - hs * 0.15f, hcy + hs * 0.35f);
        WeatherIcons.wave(getContext(), c, hcx, hcy, hs, fg);
        c.restore();
        if (cFlip) return;

        pTime.setColor(fg);
        c.drawText(clockText, cTimeX, cTimeBase, pTime);

        if (!cWx.isEmpty()) {
            pTemp.setColor(fg);
            pCond.setColor(fg);
            pSoft.setColor(soft);
            c.drawText(cTempText, cWxX, cTempBase, pTemp);
            c.drawText(cCondText, cWxX, cCondBase, pCond);
            if (cWxPin > 0) WeatherIcons.pin(getContext(), c, cWxX + 11 * u, cHlBase - Ui.halfCap(pSoft), 23 * u, soft);
            c.drawText(cHlText, cWxX + cWxPin, cHlBase, pSoft);
            if (!WeatherIcons.draw(getContext(), c, cSymbol, cSymX, cSymY, cSymSize)) {
                Symbols.draw(getContext(), c, cSymbol, cSymX, cSymY, cSymSize * 0.8f, fg);
            }
        }

        pNum.setColor(fg);
        pDay.setColor(fg);
        pSoft.setColor(soft);
        c.drawText(cNumText, cDateX, cNumBase, pNum);
        c.drawText(cDayText, cDateX, cDayBase, pDay);
        if (!cNoteText.isEmpty()) {
            Symbols.draw(getContext(), c, "bedtime", cDateX + (cNoteSym - 10 * u) / 2, cNoteBase - Ui.halfCap(pSoft), 23 * u, soft);
            c.drawText(cNoteText, cDateX + cNoteSym, cNoteBase, pSoft);
        }
    }

    /**
     * Transparent glass where the real Liquid Glass shader can't run (Android 12 and older): a light tint (a little black
     * at night, white by day: clearTint) instead of the half-dark fill, the sheen and the rim. False where the shader runs.
     */
    private boolean clearGlass(Canvas c, RectF r, float radius) {
        if (scene.hasLiquid() && !liteOn()) return false;   // Lite never runs the shader
        frostVeil.setColor(clearTint(r));
        c.drawRoundRect(r, radius, radius, frostVeil);
        if (sheenShader == null) {
            sheenShader = new LinearGradient(0, 0, 0, 1, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            frostSheen.setShader(sheenShader);
        }
        lightFrom(r, sheenMatrix, 0.5f, 120 * k);
        sheenShader.setLocalMatrix(sheenMatrix);
        // The shelf's edge does the work: little sheen, so the scene stays clean behind the apps
        frostSheen.setAlpha(Math.round(255 * tone(0.16f, 0.12f) * (group == G_SHELF && clearOn() ? 0.4f : 1)));
        c.drawRoundRect(r, radius, radius, frostSheen);
        lightGlow(c, r, radius);
        glassRim(c, r, radius);
        return true;
    }

    /**
     * The edge of the glass, as light catches it: bright along the top, fading to almost nothing down the sides, and a
     * faint line again at the bottom (one gradient for every card, moved to each). Thin: 1 px at 1080p.
     */
    /**
     * Turns a 0 → 1 gradient (bright → dim, along y) across `r` so its bright end faces the sun or the moon of the ink
     * mountains (from above when there is none): the glass catches the light on the side the light comes from.
     * `part` of the card's depth along that line (at most `max` px).
     */
    private void lightFrom(RectF r, Matrix m, float part, float max) {
        float cx = r.centerX(), cy = r.centerY();
        float lx = cx, ly = -h;   // from straight above
        if (sceneLight()) {
            lx = lightAt[0];
            ly = lightAt[1];
        }
        float dx = lx - cx, dy = ly - cy, len = (float) Math.hypot(dx, dy);
        if (len < 1) { dx = 0; dy = -1; } else { dx /= len; dy /= len; }
        float depth = Math.abs(r.width() * dx) + Math.abs(r.height() * dy);   // the card's size along the light
        float l = Math.min(depth * part, max);
        m.setScale(1, l);
        m.postRotate((float) Math.toDegrees(Math.atan2(dx, -dy)));
        m.postTranslate(cx + dx * depth / 2, cy + dy * depth / 2);
    }

    /**
     * The sun's or the moon's light falling on the glass: a soft white glow on the side that faces it, fading
     * across the card (ink mountains only, when there is a sun or a moon).
     */
    private void lightGlow(Canvas c, RectF r, float radius) {
        if (!sceneLight()) return;
        if (glowShader == null) {
            glowShader = new RadialGradient(0, 0, 1, new int[] {0xFFFFFFFF, 0x59FFFFFF, 0x00FFFFFF},
                    new float[] {0, 0.45f, 1}, Shader.TileMode.CLAMP);
            glowPaint.setShader(glowShader);
        }
        float cx = r.centerX(), cy = r.centerY(), dx = lightAt[0] - cx, dy = lightAt[1] - cy;
        float len = (float) Math.hypot(dx, dy);
        if (len < 1) return;
        dx /= len;
        dy /= len;
        // Centered on the edge facing the light, as big as the card
        float ex = cx + dx * r.width() / 2, ey = cy + dy * r.height() / 2, size = Math.max(r.width(), r.height()) * 0.9f;
        glowMatrix.setScale(size, size);
        glowMatrix.postTranslate(ex, ey);
        glowShader.setLocalMatrix(glowMatrix);
        // White light at any hour (the sky's own color already shows through the glass), soft
        glowPaint.setAlpha(Math.round(255 * Ui.clamp(inkSky.lightStrength()) * tone(0.2f, 0.12f)));
        c.drawRoundRect(r, radius, radius, glowPaint);
    }

    private void glassRim(Canvas c, RectF r, float radius) {
        if (rimShader == null) {
            rimShader = new LinearGradient(0, 0, 0, 1, new int[] {0xFFFFFFFF, 0x26FFFFFF, 0x0FFFFFFF, 0x40FFFFFF},
                    new float[] {0, 0.3f, 0.75f, 1}, Shader.TileMode.CLAMP);
            frostRim.setShader(rimShader);
            frostRim.setStyle(Paint.Style.STROKE);
        }
        lightFrom(r, rimMatrix, 1, Float.MAX_VALUE);
        rimShader.setLocalMatrix(rimMatrix);
        frostRim.setStrokeWidth(Math.max(1, k));
        frostRim.setAlpha(Math.round(255 * tone(0.75f, 0.45f)));
        c.drawRoundRect(r, radius, radius, frostRim);
    }

    /** One card: its soft shadow, then the glass (the shelf's), or a flat panel. */
    private void glassCard(Canvas c, RectF r, float radius) {
        if (flatOn()) {
            flatPanel(c, r, radius, 1);
            return;
        }
        float u = cU;
        tmp.set(r);
        tmp.offset(0, 14 * u);
        shadow.setColor(tone(0x1A000000, 0x47000000));
        shadows.draw(c, tmp, radius, SHADOW_BLUR * k, shadow);
        if (clearGlass(c, r, radius)) return;
        scene.liquid(c, r, radius, tone(0xFFFFFFFF, SMOKE), tone(0.42f, 0.12f), tone(0.03f, 0.08f),
                tone(24, 28) * u, tone(18, 22) * u, tone(0.65f, 0.95f), 1);
    }

    private void drawClock(Canvas c) {
        float x = MARGIN * k;
        if (greetW < 0) {
            greetW = lDate.measureText(greetText);
            waveW = lWave.measureText(Ui.WAVE);
            restW = lDate.measureText(dateRest);
        }
        float dateBase = L_DATE_BASE * k, gx = x - Ui.leftBearing(lDate, greetText), hx = gx + greetW + 10 * k;
        c.drawText(greetText, gx, dateBase, lDate);
        // The hand turns about its wrist (bottom right of the glyph)
        c.save();
        c.rotate(Ui.waveAngle(SystemClock.uptimeMillis() - waveAt), hx + waveW * 0.7f, dateBase);
        c.drawText(Ui.WAVE, hx, dateBase + 2 * k, lWave);
        c.restore();
        c.drawText(dateRest, hx + waveW, dateBase, lDate);
        c.drawText(clockText, x - Ui.leftBearing(lClock, clockText), L_CLOCK_BASE * k, lClock);
        // English: 12-hour time, with a smaller AM / PM after it.
        if (!amPmText.isEmpty()) {
            float end = x - Ui.leftBearing(lClock, clockText) + lClock.measureText(clockText);
            c.drawText(amPmText, end + 20 * k, L_CLOCK_BASE * k, lAmPm);
        }
        HomeData.Weather wx = data.weather;
        if (!Prefs.weather() || Double.isNaN(wx.temp)) {
            drawPrayerLine(c, x, 40 * k);
            return;
        }
        if (data.weatherAt != weatherLineAt || Prefs.version != weatherLinePrefs || !Ui.language.equals(weatherLineLanguage)) {
            weatherLineAt = data.weatherAt;
            weatherLinePrefs = Prefs.version;
            weatherLineLanguage = Ui.language;
            weatherLine = HomeData.degrees(wx.temp) + "  " + HomeData.condition(wx.code, wx.isDay) + "   "
                    + (Ui.indo ? "Maks " + HomeData.degrees(wx.max) + "  Min " + HomeData.degrees(wx.min)
                    : Ui.en ? "H:" + HomeData.degrees(wx.max) + "  L:" + HomeData.degrees(wx.min)
                    : "Máx. " + HomeData.degrees(wx.max) + "  Mín. " + HomeData.degrees(wx.min));
        }
        float size = 40 * k, base = L_WEATHER_BASE * k;
        String symbol = Symbols.weather(wx.code, wx.isDay);
        float sw = Symbols.width(getContext(), symbol, size);
        Symbols.draw(getContext(), c, symbol, x + sw / 2, base - Ui.halfCap(lWeather), size, lWeather.getColor());
        c.drawText(weatherLine, x + sw + 16 * k, base, lWeather);
        drawPrayerLine(c, x, sw);
    }

    /** "Maghrib 17:45 · in 2 h 5 min" under the weather (Prefs.prayerTimes()). */
    private void drawPrayerLine(Canvas c, float x, float symbolWidth) {
        if (!Prefs.prayerTimes() || !refreshPrayers()) return;
        float size = 34 * k, base = (L_QUOTES_BASE - 2) * k;
        float sw = Symbols.width(getContext(), "bedtime", size);
        Symbols.draw(getContext(), c, "bedtime", x + symbolWidth / 2, base - Ui.halfCap(lWeather), size, lWeather.getColor());
        c.drawText(prayerLine, x + Math.max(sw, symbolWidth) + 16 * k, base, lWeather);
    }

    /** Works out today's prayer times and the next one, once a minute; false without a location. */
    private boolean refreshPrayers() {
        long now = System.currentTimeMillis(), minute = now / 60_000;
        if (minute == prayerMinute && prayerToday != null) return true;
        double lat, lon;
        try {
            lat = Double.parseDouble(Prefs.latitude());
            lon = Double.parseDouble(Prefs.longitude());
        } catch (Exception e) {
            return false;
        }
        prayerMinute = minute;
        prayerToday = PrayerTimes.times(lat, lon, now, 0);
        long[] next = PrayerTimes.next(lat, lon, now);
        prayerNext = prayerNextIndex = (int) next[0];
        prayerNextAt = next[1];
        // Tomorrow's Subuh (after Isya): no row of today's list is "next".
        if (prayerNextAt != prayerToday[prayerNext]) prayerNext = -1;
        for (int i = 0; i < 5; i++) prayerTimeText[i] = clock24(prayerToday[i]);
        long left = Math.max(0, (prayerNextAt - now + 59_999) / 60_000);
        String h = Ui.indo ? " jam " : " h ", m = Ui.indo ? " menit" : " min";
        String in = left >= 60 ? (left / 60) + h + (left % 60) + m : left + m;
        prayerCountdown = Ui.indo ? in + " lagi" : Ui.tr("em ", "in ") + in;
        prayerLine = PrayerTimes.name((int) next[0]) + " " + clock24(prayerNextAt) + "  ·  " + prayerCountdown;
        return true;
    }

    private static String clock24(long at) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(at);
        return String.format(java.util.Locale.ROOT, "%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE));
    }

    // MARK: - For You (the Movie wallpaper): billboard, categories, the row of films, the top right

    /** Paints, gradients and the layout's text for For You (made with the other paints, for the UI's size). */
    private void makeForYouPaints() {
        fyCat = Ui.text(Ui.medium, 26 * k, 0xFFFFFFFF);
        fyTitle = new TextPaint(Ui.text(Ui.displaySemibold, 34 * k, 0xFFFFFFFF));
        fyTitle.setLetterSpacing(-0.02f);
        fyMeta = Ui.numbers(Ui.medium, 22 * k, FY_SOFT);
        fyBadge = Ui.numbers(Ui.semibold, 16 * k, 0xFFFFFFFF);
        fyStory = new TextPaint(Ui.text(Ui.regular, 22 * k, FY_SOFT));
        fyChip = Ui.text(Ui.semibold, 15 * k, 0xFFFFFFFF);
        fyService = Ui.text(Ui.semibold, 24 * k, 0xFFFFFFFF);
        fyClock = Ui.numbers(Ui.semibold, 28 * k, 0xFFFFFFFF);
        fyCapsule = Ui.numbers(Ui.medium, 26 * k, 0xFFFFFFFF);
        fyPrayer = Ui.numbers(Ui.medium, 24 * k, 0xFFFFFFFF);
        fyPrayer.setShadowLayer(16 * k, 0, 1 * k, 0x66000000);
        fyRing.setStyle(Paint.Style.STROKE);
        fyShaderK = -1;
    }

    /** Tints of the dark backdrop the artwork fades into (the prototype's #0D0F15). */
    private static int base(float alpha) {
        return Ui.alpha(FY_BASE, alpha);
    }

    /**
     * The billboard, behind everything (the sky layer): the dark backdrop, the selected film's artwork on the right
     * (crossfading to the next, breathing while you rest on it), fading into the dark on the left and toward the shelf.
     * The fades are drawn on top in the backdrop's color, so no offscreen mask is needed. The frost (a software canvas)
     * reads the artwork's small copy.
     */
    private void drawBillboard(Canvas c, long up) {
        boolean gpu = c.isHardwareAccelerated();
        c.drawColor(FY_BASE);
        if (fyShaderK != k) {
            fyShaderK = k;
            // The shade from the top left corner (the card's), along the diagonal: 20% there, gone three quarters across
            float d = (w + h) / 2f;
            fyWashShader = new LinearGradient(0, 0, d, d, new int[] {base(0.2f), base(0.12f), base(0)},
                    new float[] {0, 0.4f, 0.75f}, Shader.TileMode.CLAMP);
            fyFadeShader = new LinearGradient(0, 0, 0, h, new int[] {base(0.2f), base(0), base(0), base(0.45f)},
                    new float[] {0, 0.2f, 0.65f, 1}, Shader.TileMode.CLAMP);
        }
        float fade = artFadeAt == 0 ? 1 : fadeEase(artFadeAt, up, ART_FADE_MS);
        if (artTo != null) {
            breathe(gpu && Prefs.wallpaperMotion() ? up : -1);
            if (artFrom != null && fade < 1) drawArt(c, artFrom, 1, gpu);
            drawArt(c, artTo, fade, gpu);
        }
        fyShade.setShader(fyWashShader);
        c.drawRect(0, 0, w, h, fyShade);
        fyShade.setShader(fyFadeShader);
        c.drawRect(0, 0, w, 0.2f * h, fyShade);
        c.drawRect(0, 0.65f * h, w, h, fyShade);
        fyShade.setShader(null);
        float veil = skyVeilOff ? 0 : skyVeil();
        if (veil > 0.002f) {
            fill.setShader(null);
            fill.setColor(Ui.alpha(0xFF000000, veil));
            c.drawRect(screen, fill);
        }
    }

    // The artwork's slow breathing (22 s): zoom and a drift, eased between four keyframes, as in the prototype
    private static final float[] BREATHE_T = {0, 0.3f, 0.6f, 1}, BREATHE_S = {1.05f, 1.13f, 1.09f, 1.05f},
            BREATHE_X = {0, -26, -8, 0}, BREATHE_Y = {0, -10, -18, 0};
    private float breatheS = 1.06f, breatheX, breatheY;

    /** The artwork's zoom and offset at `up` (-1: still, slightly zoomed). */
    private void breathe(long up) {
        if (up < 0) {
            breatheS = 1.06f;
            breatheX = breatheY = 0;
            return;
        }
        float t = (up % BREATHE_MS) / (float) BREATHE_MS;
        int i = t < BREATHE_T[1] ? 0 : t < BREATHE_T[2] ? 1 : 2;
        float e = smoothstep(BREATHE_T[i], BREATHE_T[i + 1], t);
        breatheS = BREATHE_S[i] + (BREATHE_S[i + 1] - BREATHE_S[i]) * e;
        breatheX = BREATHE_X[i] + (BREATHE_X[i + 1] - BREATHE_X[i]) * e;
        breatheY = BREATHE_Y[i] + (BREATHE_Y[i + 1] - BREATHE_Y[i]) * e;
    }

    /** One artwork over the billboard's area (its full height, centered), zoomed and moved by the breathing. */
    private void drawArt(Canvas c, Recs.Art a, float alpha, boolean gpu) {
        Bitmap b = gpu ? a.big : a.small;
        if (b == null || alpha <= 0.004f) return;
        float dh = FY_ART_H * k, dw = dh * b.getWidth() / b.getHeight();
        if (dw < FY_ART_W * k) {
            dw = FY_ART_W * k;
            dh = dw * b.getHeight() / b.getWidth();
        }
        float cx = (FY_ART_X + FY_ART_W / 2) * k, cy = FY_ART_H / 2 * k;
        float sx = dw * breatheS / b.getWidth(), sy = dh * breatheS / b.getHeight();
        artMatrix.setScale(sx, sy);
        artMatrix.postTranslate(cx - dw * breatheS / 2 + breatheX * k, cy - dh * breatheS / 2 + breatheY * k);
        fyPaint.setAlpha(Math.round(255 * Math.min(1, alpha)));
        c.drawBitmap(b, artMatrix, fyPaint);
        fyPaint.setAlpha(255);
    }

    /** The film on the billboard follows the selected card; its artwork crossfades in once it's ready. */
    private void syncBill() {
        Recs.Pick p = cards.isEmpty() ? null : cards.get(Math.min(cardIndex, cards.size() - 1));
        boolean other = p == null ? bill != null : bill == null || !Recs.key(p).equals(Recs.key(bill));
        long up = SystemClock.uptimeMillis();
        if (other) {
            // The deck moves from where it was: the card before comes forward or the next one swings in. A new
            // category deals a fresh deck (the top card swings in, nothing behind it)
            deckFrom = deckTab == tab && bill != null ? deckIndex : -1;
            deckAt = up;
            deckIndex = cardIndex;
            deckTab = tab;
            wake();
        }
        if (other || p != bill) {
            bill = p;
            heroDirty = true;
        }
        if (p == null) return;
        Recs.Art a = recs.art(p);
        if (cardIndex + 1 < cards.size()) recs.art(cards.get(cardIndex + 1));   // the next one, ready for →
        if (a != null && a != artTo) {
            // In the middle of another crossfade, start from whichever is more visible
            if (artFadeAt == 0 || fadeEase(artFadeAt, up, ART_FADE_MS) >= 0.5f) artFrom = artTo;
            artTo = a;
            artFadeAt = up;
            wake();
        }
    }

    /**
     * A film's card in the deck: its title and story laid out for the card's width. Made once per film and kept for the
     * few on screen (the three of the deck and the one swinging away).
     */
    private static final class Card {
        StaticLayout title, story;
        String badge = "", meta = "";
        boolean detailed;
    }

    private final Map<String, Card> deckCards = new LinkedHashMap<>();

    private Card cardOf(Recs.Pick p) {
        String key = Recs.key(p);
        Card card = deckCards.get(key);
        if (card != null && card.detailed == p.detailed) return card;
        card = new Card();
        card.detailed = p.detailed;
        float width = (FY_DECK_W - 2 * FY_CARD_PAD) * k;
        String title = p.title == null ? "" : p.title;
        card.title = StaticLayout.Builder.obtain(title, 0, title.length(), fyTitle, Math.max(1, Math.round(width)))
                .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0, 1.0f).setIncludePad(false).build();
        card.badge = tab == 1 ? Ui.tr("Nos cinemas", "In cinemas") : tab == 2 ? Ui.tr("Em breve", "Coming soon")
                : p.rating == null ? "" : p.rating;
        String when = tab == 2 && p.release > 0 ? Ui.dayMonth(p.release) : p.year == null ? "" : p.year;
        StringBuilder meta = new StringBuilder(when);
        if (p.info != null && !p.info.isEmpty()) meta.append(meta.length() > 0 ? "  ·  " : "").append(p.info);
        card.meta = meta.toString();
        String story = p.story == null ? "" : p.story;
        card.story = StaticLayout.Builder.obtain(story, 0, story.length(), fyStory, Math.max(1, Math.round(width)))
                .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0, 1.25f).setIncludePad(false).build();
        deckCards.put(key, card);
        while (deckCards.size() > 8) deckCards.remove(deckCards.keySet().iterator().next());
        return card;
    }

    /** The deck's text is laid out again for a new size, language or category (the badge depends on the category). */
    private void layoutBill() {
        deckCards.clear();
    }

    /** What the film's card shows and OK opens: its service ("netflix"...), else "trailer", else null. */
    private static String mark(Recs.Pick p) {
        if (p == null) return null;
        if (p.pkg != null && p.app != null) return p.app;
        return p.trailer != null ? "trailer" : null;
    }

    /** A service's white logo (assets/services, Simple Icons), or null: its name is written instead. */
    private Bitmap serviceLogo(String app) {
        if (app == null) return null;
        if (serviceLogos.containsKey(app)) return serviceLogos.get(app);
        Bitmap b = null;
        try (java.io.InputStream in = getContext().getAssets().open("services/" + app + ".png")) {
            Bitmap color = android.graphics.BitmapFactory.decodeStream(in);
            if (color != null) {
                b = color.extractAlpha();
                color.recycle();
                b.setHasMipMap(true);
            }
        } catch (java.io.IOException ignored) {
        }
        serviceLogos.put(app, b);
        return b;
    }

    private static int serviceColor(String app) {
        return "netflix".equals(app) ? 0xFFE50914 : "youtube".equals(app) ? 0xFFFF0000 : 0xFFFFFFFF;
    }

    /**
     * The service's logo `height` tall (or its name in `text`), or YouTube's red logo and "Trailer", from `left`
     * centered on `cy`; returns its width. With `draw` false, only measures.
     */
    private float drawMark(Canvas c, String mark, float left, float cy, float height, Paint text, float alpha, boolean draw) {
        if (mark == null) return 0;
        boolean trailer = mark.equals("trailer");
        String app = trailer ? "youtube" : mark;
        Bitmap logo = serviceLogo(app);
        float x = left;
        if (logo != null) {
            float lh = trailer ? height * 0.8f : height, lw = lh * logo.getWidth() / logo.getHeight();
            if (draw) {
                tmp.set(x, cy - lh / 2, x + lw, cy + lh / 2);
                bitmapPaint.setColor(serviceColor(app));
                bitmapPaint.setAlpha(Math.round(255 * alpha));
                c.drawBitmap(logo, null, tmp, bitmapPaint);
                bitmapPaint.setColor(0xFFFFFFFF);
            }
            x += lw;
            if (!trailer) return x - left;
            x += height * 0.3f;
        }
        String name = trailer ? "Trailer" : Recs.serviceName(fakePick(mark));
        if (name == null) name = "";
        if (draw) {
            text.setAlpha(Math.round(255 * alpha));
            c.drawText(name, x, cy + Ui.halfCap(text), text);
            text.setAlpha(255);
        }
        return x + text.measureText(name) - left;
    }

    private final Recs.Pick markPick = new Recs.Pick();

    private Recs.Pick fakePick(String app) {
        markPick.app = app;
        return markPick;
    }

    private void drawForYou(Canvas c) {
        long up = SystemClock.uptimeMillis();
        drawCategories(c);
        drawDeck(c, up);
    }

    /** The categories: one glass pill, the chosen one marked by a light that slides to it (white when focused). */
    private void drawCategories(Canvas c) {
        float radius = catPill.height() / 2;
        fyGlass(c, catPill, radius);
        float focus = Ui.clamp(topFocus[tab].value);
        float cw = catSlideW.value * k, cx = catSlide.value * k;
        catLight.set(cx - cw / 2, topRects[0].top, cx + cw / 2, topRects[0].bottom);
        float rr = catLight.height() / 2;
        if (focus > 0.01f) {
            tmp.set(catLight);
            tmp.offset(0, 6 * k);
            shadow.setColor(Ui.alpha(0xFF000000, 0.25f * focus));
            shadows.draw(c, tmp, rr, SHADOW_BLUR * k, shadow);
        }
        fill.setShader(null);
        fill.setColor(blend(0x38FFFFFF, 0xEBFFFFFF, focus));
        c.drawRoundRect(catLight, rr, rr, fill);
        if (focus < 0.99f) {
            fyRing.setColor(Ui.alpha(0xFFFFFFFF, 0.3f * (1 - focus)));
            fyRing.setStrokeWidth(Math.max(1, k));
            c.drawRoundRect(catLight, rr, rr, fyRing);
        }
        for (int i = 0; i < CATS; i++) {
            RectF r = topRects[i];
            fyCat.setColor(i == tab ? blend(0xFFFFFFFF, 0xFF12141A, focus) : FY_SOFT);
            String name = tabs()[i];
            c.drawText(name, r.centerX() - fyCat.measureText(name) / 2, r.centerY() + Ui.halfCap(fyCat), fyCat);
        }
    }

    /** For You's glass (the pill, the capsule): the shelf's clear glass, smoked. */
    private void fyGlass(Canvas c, RectF r, float radius) {
        tmp.set(r);
        tmp.offset(0, 14 * k);
        shadow.setColor(0x40000000);
        shadows.draw(c, tmp, radius, SHADOW_BLUR * k, shadow);
        fyGlassFill(c, r, radius);
    }

    /** The glass alone (the corner buttons draw their own shadow). */
    private void fyGlassFill(Canvas c, RectF r, float radius) {
        if (clearGlass(c, r, radius)) return;
        scene.liquid(c, r, radius, SMOKE, 0.12f, 0.08f, 28 * k, 22 * k, 0.95f, 1);
    }

    /**
     * Where a card sits for its depth in the deck: 0 on top, 1 and 2 behind it (moved right and down, turned a little,
     * smaller), -1 off to the right, where a card comes from and goes to. out: x, y (px at 1080p), degrees, scale,
     * the card's alpha, its content's alpha.
     */
    private static void pose(float depth, float[] out) {
        float[][] p = {
            {120, 20, 5, 1, 0, 1},       // -1: off the deck, a little to the right (it fades in and out from there)
            {0, 0, 0, 1, 1, 1},          // 0: on top
            {30, 10, 4, 0.97f, 1, 0.35f},
            {58, 22, 8, 0.94f, 0.8f, 0.15f},
            {86, 34, 12, 0.91f, 0, 0},   // 3: gone behind
        };
        int i = Math.max(0, Math.min(3, (int) Math.floor(depth + 1)));
        float t = Ui.clamp(depth + 1 - i);
        for (int j = 0; j < 6; j++) out[j] = p[i][j] + (p[i + 1][j] - p[i][j]) * t;
    }

    private final float[] poseA = new float[6], poseB = new float[6];

    /**
     * The deck: the selected film's card on top, the two before it behind. When the selection moves on, the next card
     * swings in from the right and lands on the deck (DECK_MS) while the others sink back a step; when it moves back,
     * the top card swings away and the others come forward.
     */
    private void drawDeck(Canvas c, long up) {
        if (cards.isEmpty()) {
            if (recs.error().isEmpty()) {
                fyStory.setAlpha(255);
                c.drawText(Ui.tr("Carregando filmes…", "Loading films…"), MARGIN * k, (FY_DECK_TOP + 60) * k, fyStory);
            }
            return;
        }
        float t = deckAt == 0 ? 1 : Ui.clamp((up - deckAt) / (float) DECK_MS);
        boolean back = deckFrom > cardIndex;
        // Back to front: the card swinging away (when going back) is drawn last, over the deck
        int first = Math.max(0, cardIndex - 2), last = back && t < 1 ? Math.min(cards.size() - 1, deckFrom) : cardIndex;
        for (int i = first; i <= last; i++) {
            float depthNow = cardIndex - i, depthBefore = deckFrom < 0 ? depthNow + (i == cardIndex ? -1 : 1) : deckFrom - i;
            // The card leaving eases in (it speeds away); the others ease out (they land softly)
            float e = i > cardIndex ? t * t * (2 - t) * t : 1 - (float) Math.pow(1 - t, 4);
            pose(Math.max(-1, Math.min(3, depthBefore)), poseA);
            pose(Math.max(-1, Math.min(3, depthNow)), poseB);
            for (int j = 0; j < 6; j++) poseA[j] += (poseB[j] - poseA[j]) * e;
            if (poseA[4] <= 0.01f) continue;
            drawCard(c, cards.get(i), poseA, i == cardIndex && t >= 1);
        }
    }

    /** One card at its pose: turned about a point under its bottom edge, like a card held from below. */
    private void drawCard(Canvas c, Recs.Pick p, float[] pose, boolean top) {
        float left = MARGIN * k, topY = FY_DECK_TOP * k, cw = FY_DECK_W * k, ch = FY_DECK_H * k, r = 32 * k;
        float px = left + cw / 2, py = topY + ch * 1.1f;
        float alpha = pose[4], content = pose[5] * alpha;
        c.save();
        c.translate(pose[0] * k, pose[1] * k);
        c.rotate(pose[2], px, py);
        c.scale(pose[3], pose[3], px, py);
        cell.set(left, topY, left + cw, topY + ch);
        tmp.set(cell);
        tmp.offset(0, 30 * k);
        shadow.setColor(Ui.alpha(0xFF000000, 0.45f * alpha));
        shadows.draw(c, tmp, r, DEEP_BLUR * k, shadow);
        // An opaque dark card (the artwork behind is the film's own: no picture on it), darker the further back it
        // sits, light along its top edge, the rim. Opaque, so the cards behind don't show through the top one.
        fill.setShader(null);
        fill.setColor(Ui.alpha(blend(0xFF0A0B0F, 0xFF161922, pose[5]), alpha));
        c.drawRoundRect(cell, r, r, fill);
        if (sheenShader == null) {
            sheenShader = new LinearGradient(0, 0, 0, 1, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            frostSheen.setShader(sheenShader);
        }
        lightFrom(cell, sheenMatrix, 0.5f, 140 * k);
        sheenShader.setLocalMatrix(sheenMatrix);
        frostSheen.setAlpha(Math.round(255 * 0.1f * alpha));
        c.drawRoundRect(cell, r, r, frostSheen);
        glassRim(c, cell, r);
        if (content > 0.01f) {
            float pad = FY_CARD_PAD * k, x = left + pad, y = topY + 40 * k;
            // The header: the service (or the trailer) and the round button OK presses
            String mark = mark(p);
            if (mark != null) drawMark(c, mark, x, y + 22 * k, mark.equals("trailer") ? 28 * k : 34 * k, fyService, content, true);
            float bx = left + cw - pad - 22 * k, by = y + 22 * k;
            boolean lit = top && zone == Z_CARDS && !sheetOpen;
            fill.setColor(Ui.alpha(lit ? 0xFFFFFFFF : 0x24FFFFFF, content));
            c.drawCircle(bx, by, 22 * k, fill);
            if (!lit) {
                fyRing.setShader(null);
                fyRing.setStrokeWidth(Math.max(1, k));
                fyRing.setColor(Ui.alpha(0x2EFFFFFF, content));
                c.drawCircle(bx, by, 22 * k, fyRing);
            }
            Symbols.draw(getContext(), c, "play", bx + 1.5f * k, by, 20 * k, Ui.alpha(lit ? 0xFF12141A : 0xFFFFFFFF, content));
            Card card = cardOf(p);
            y += 44 * k + 30 * k;
            c.save();
            c.translate(x, y);
            fyTitle.setAlpha(Math.round(255 * content));
            card.title.draw(c);
            c.restore();
            y += card.title.getHeight() + 16 * k;
            // The details: a badge (the age rating, or In cinemas / Coming soon), then the year, genre and runtime
            float mx = x, mcy = y + 15 * k;
            if (!card.badge.isEmpty()) {
                float bw = fyBadge.measureText(card.badge) + 18 * k;
                tmp.set(mx, mcy - 14 * k, mx + bw, mcy + 14 * k);
                fyRing.setShader(null);
                fyRing.setStrokeWidth(1.5f * k);
                fyRing.setColor(Ui.alpha(0xFFFFFFFF, 0.45f * content));
                c.drawRoundRect(tmp, 7 * k, 7 * k, fyRing);
                fyBadge.setAlpha(Math.round(255 * content));
                c.drawText(card.badge, mx + 9 * k, mcy + Ui.halfCap(fyBadge), fyBadge);
                mx += bw + 12 * k;
            }
            fyMeta.setColor(Ui.alpha(FY_SOFT, content));
            fitPaint.set(fyMeta);
            c.drawText(TextUtils.ellipsize(card.meta, fitPaint, left + cw - pad - mx, TextUtils.TruncateAt.END).toString(), mx, mcy + Ui.halfCap(fyMeta), fyMeta);
            y += 30 * k + 14 * k;
            c.save();
            c.translate(x, y);
            fyStory.setAlpha(Math.round((FY_SOFT >>> 24) * content));
            card.story.draw(c);
            c.restore();
        }
        c.restore();
    }

    // MARK: - Lite: the theme for TVs with little memory. An aurora drawn once, the clock as text, the shelf as flat
    // glass (the TV's readings are in Settings → TV Status). Nothing here holds a bitmap but the shelf logos and the camera still.

    private boolean liteOn() {
        return Prefs.lite();
    }

    private Shader liteBase, liteTeal, liteViolet, liteWarm;
    private float liteK = -1;
    private Paint ltGreet, ltTime, ltDate, ltLine;

    /** A near-black navy with three soft colour fields: teal low at the left, violet at the right, a warm touch by the shelf. */
    private void drawAurora(Canvas c) {
        if (liteK != k) {
            liteK = k;
            liteBase = new LinearGradient(0, 0, w * 0.6f, h, new int[] {0xFF070A14, 0xFF0B1020, 0xFF0D1226}, new float[] {0, 0.5f, 1}, Shader.TileMode.CLAMP);
            liteTeal = new RadialGradient(0.08f * w, 1.08f * h, 0.47f * w, new int[] {0x8C1A7884, 0x001A7884}, new float[] {0, 0.7f}, Shader.TileMode.CLAMP);
            liteViolet = new RadialGradient(0.96f * w, 0.6f * h, 0.57f * w, new int[] {0x806040AA, 0x006040AA}, new float[] {0, 0.7f}, Shader.TileMode.CLAMP);
            liteWarm = new RadialGradient(0.55f * w, 1.08f * h, 0.36f * w, new int[] {0x38BE6E46, 0x00BE6E46}, new float[] {0, 0.7f}, Shader.TileMode.CLAMP);
        }
        // The paint's color sets the alpha of a shader too: opaque for the gradients (the drawer's veil below leaves
        // its transparency on the paint otherwise, and the next frame went black)
        fill.setColor(0xFFFFFFFF);
        for (Shader s : new Shader[] {liteBase, liteTeal, liteViolet, liteWarm}) {
            fill.setShader(s);
            c.drawRect(screen, fill);
        }
        fill.setShader(null);
        float veil = skyVeilOff ? 0 : skyVeil();
        if (veil > 0.002f) {
            fill.setColor(Ui.alpha(0xFF000000, veil));
            c.drawRect(screen, fill);
        }
        fill.setColor(0xFFFFFFFF);
    }

    private void makeLitePaints() {
        ltGreet = Ui.text(Ui.medium, 30 * k, 0xBFFFFFFF);
        ltTime = Ui.numbers(Ui.light, 200 * k, 0xFFFFFFFF);
        ltTime.setLetterSpacing(-0.03f);
        ltDate = Ui.text(Ui.medium, 32 * k, 0xD9FFFFFF);
        ltLine = Ui.text(Ui.medium, 26 * k, 0x9EFFFFFF);
    }

    /** The clock block, top left: the greeting with the waving hand, the time, the date, weather and city, the next prayer. */
    private void drawLiteClock(Canvas c) {
        float x = MARGIN * k, up = SystemClock.uptimeMillis();
        float base = (L_BUTTON_CY + 10) * k;
        c.drawText(greetText, x, base, ltGreet);
        float hs = 30 * k, hx = x + ltGreet.measureText(greetText) + 12 * k, hcy = base - Ui.halfCap(ltGreet);
        c.save();
        c.rotate(Ui.waveAngle((long) (up - waveAt)), hx + hs * 0.35f, hcy + hs * 0.35f);
        WeatherIcons.wave(getContext(), c, hx + hs / 2, hcy, hs, ltGreet.getColor());
        c.restore();
        c.drawText(clockText, x - Ui.leftBearing(ltTime, clockText), 300 * k, ltTime);
        c.drawText(Ui.date(System.currentTimeMillis()), x, 350 * k, ltDate);
        // Weather and city on one line; the next prayer under them
        HomeData.Weather wx = data.weather;
        boolean weather = Prefs.weather() && !Double.isNaN(wx.temp);
        float y = 396 * k, lx = x;
        if (weather) {
            String symbol = Symbols.weather(wx.code, wx.isDay);
            float ih = 26 * k, iw = ih * WeatherIcons.ASPECT;
            if (!WeatherIcons.draw(getContext(), c, symbol, lx + iw / 2, y - Ui.halfCap(ltLine), ih)) Symbols.draw(getContext(), c, symbol, lx + iw / 2, y - Ui.halfCap(ltLine), 24 * k, ltLine.getColor());
            lx += iw + 10 * k;
            String t = HomeData.degrees(wx.temp) + " " + HomeData.condition(wx.code, wx.isDay);
            c.drawText(t, lx, y, ltLine);
            lx += ltLine.measureText(t) + 24 * k;
        }
        String city = Prefs.city().isEmpty() ? Config.CITY : Prefs.city();
        if (!city.isEmpty()) {
            if (weather) {
                fill.setShader(null);
                fill.setColor(0x40FFFFFF);
                c.drawRect(lx, y - 22 * k, lx + Math.max(1, k), y + 2 * k, fill);
                lx += 24 * k;
            }
            WeatherIcons.pin(getContext(), c, lx + 11 * k, y - Ui.halfCap(ltLine), 22 * k, ltLine.getColor());
            c.drawText(city, lx + 30 * k, y, ltLine);
        }
        if (Prefs.prayerTimes() && refreshPrayers()) {
            y += 42 * k;
            Symbols.draw(getContext(), c, "bedtime", x + 11 * k, y - Ui.halfCap(ltLine), 22 * k, ltLine.getColor());
            c.drawText(prayerLine, x + 30 * k, y, ltLine);
        }
    }


    /** `image` covering `r` (cropped to its shape, centered), with rounded corners: a shader, no clip. */
    private void coverImage(Canvas c, Bitmap image, RectF r, float radius, float alpha) {
        if (alpha <= 0.004f) return;
        BitmapShader shader = imageShaders.get(image);
        if (shader == null) {
            shader = new BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            imageShaders.put(image, shader);
        }
        float s = Math.max(r.width() / image.getWidth(), r.height() / image.getHeight());
        imageMatrix.setScale(s, s);
        imageMatrix.postTranslate(r.centerX() - image.getWidth() * s / 2, r.centerY() - image.getHeight() * s / 2);
        shader.setLocalMatrix(imageMatrix);
        imageFill.setShader(shader);
        imageFill.setAlpha(Math.round(255 * Math.min(1, alpha)));
        c.drawRoundRect(r, radius, radius, imageFill);
        imageFill.setShader(null);
        imageFill.setAlpha(255);
    }

    /**
     * The top right, before the buttons: the clock, the weather and the place in one glass capsule; under it, the next
     * prayer and how long until it.
     */
    private void drawTopRight(Canvas c) {
        HomeData.Weather wx = data.weather;
        boolean weather = Prefs.weather() && !Double.isNaN(wx.temp);
        if (capWeatherAt != data.weatherAt || capPrefs != Prefs.version || !Ui.language.equals(capLang)) {
            capWeatherAt = data.weatherAt;
            capPrefs = Prefs.version;
            capLang = Ui.language;
            capTemp = weather ? HomeData.degrees(wx.temp) : "";
            capSymbol = weather ? Symbols.weather(wx.code, wx.isDay) : "";
            String city = Prefs.city().isEmpty() ? Config.CITY : Prefs.city();
            fitPaint.set(fyCapsule);
            capCity = city.isEmpty() ? "" : TextUtils.ellipsize(city, fitPaint, 260 * k, TextUtils.TruncateAt.END).toString();
        }
        float pad = 28 * k, gap = 22 * k, iconH = 34 * k, iconW = iconH * WeatherIcons.ASPECT, pin = 24 * k;
        float width = pad + fyClock.measureText(clockText) + pad;
        if (weather) width += 2 * gap + iconW + 8 * k + fyCapsule.measureText(capTemp);
        if (!capCity.isEmpty()) width += 2 * gap + pin + 10 * k + fyCapsule.measureText(capCity);
        float right = topRects[CATS].left - L_BUTTON_GAP * k, cy = L_BUTTON_CY * k, ch = 68 * k;
        capsule.set(right - width, cy - ch / 2, right, cy + ch / 2);
        fyGlass(c, capsule, ch / 2);
        float x = capsule.left + pad;
        c.drawText(clockText, x, cy + Ui.halfCap(fyClock), fyClock);
        x += fyClock.measureText(clockText);
        fill.setShader(null);
        if (weather) {
            fill.setColor(0x40FFFFFF);
            x += gap;
            c.drawRect(x, cy - 14 * k, x + Math.max(1, k), cy + 14 * k, fill);
            x += gap;
            if (!WeatherIcons.draw(getContext(), c, capSymbol, x + iconW / 2, cy, iconH)) {
                Symbols.draw(getContext(), c, capSymbol, x + iconW / 2, cy, 28 * k, 0xFFFFFFFF);
            }
            x += iconW + 8 * k;
            fyCapsule.setColor(0xFFFFFFFF);
            c.drawText(capTemp, x, cy + Ui.halfCap(fyCapsule), fyCapsule);
            x += fyCapsule.measureText(capTemp);
        }
        if (!capCity.isEmpty()) {
            fill.setColor(0x40FFFFFF);
            x += gap;
            c.drawRect(x, cy - 14 * k, x + Math.max(1, k), cy + 14 * k, fill);
            x += gap;
            WeatherIcons.pin(getContext(), c, x + pin / 2, cy, pin, FY_SOFT);
            x += pin + 10 * k;
            fyCapsule.setColor(FY_SOFT);
            c.drawText(capCity, x, cy + Ui.halfCap(fyCapsule), fyCapsule);
        }
        // The next prayer, right-aligned under the buttons: "☾ Dhuhr 11:36  in 1 h 31 min"
        if (!Prefs.prayerTimes() || !refreshPrayers()) return;
        // A focused button writes its name here: the prayer steps aside meanwhile
        float shown = 1;
        for (int i = CATS; i < CATS + lightButtons.size(); i++) shown = Math.min(shown, 1 - Ui.clamp(topFocus[i].value));
        if (shown <= 0.01f) return;
        float base = (FY_PRAYER_CY) * k + Ui.halfCap(fyPrayer), xr = CONTENT_R * k;
        String name = PrayerTimes.name(prayerNextIndex), at = clock24(prayerNextAt);
        fyPrayer.setColor(Ui.alpha(FY_SOFT, shown));
        float cw = fyPrayer.measureText(prayerCountdown);
        c.drawText(prayerCountdown, xr - cw, base, fyPrayer);
        xr -= cw + 16 * k;
        fyPrayer.setColor(Ui.alpha(0xFFFFFFFF, shown));
        String main = name + "  " + at;
        float mw = fyPrayer.measureText(main);
        c.drawText(main, xr - mw, base, fyPrayer);
        xr -= mw + 12 * k;
        Symbols.draw(getContext(), c, "bedtime", xr - 12 * k, FY_PRAYER_CY * k, 24 * k, Ui.alpha(FY_SOFT, shown));
    }

    /**
     * Live TV, HDMI Inputs and Settings: icon-only glass circles (light by day, smoked at night); the focused one turns
     * white with a dark icon (the tvOS focus) and its name appears below it.
     */
    private void drawLightButtons(Canvas c) {
        group = G_BUTTONS;
        applyTone();
        if (picksOn()) drawTopRight(c);
        for (int i = 0; i < Math.min(4, lightButtons.size()); i++) {
            RectF r = topRects[CATS + i];
            float f = Ui.clamp(topFocus[CATS + i].value), s = 1 + 0.1f * f, rad = r.width() / 2 * s;
            cell.set(r.centerX() - rad, r.centerY() - rad, r.centerX() + rad, r.centerY() + rad);
            tmp.set(cell);
            tmp.offset(0, (6 + 8 * f) * k);
            shadow.setColor(Ui.alpha(0xFF000000, (flatOn() ? 0 : tone(0.1f, 0.3f)) + tone(0.14f, 0.2f) * f));
            shadows.draw(c, tmp, rad, SHADOW_BLUR * k, shadow);
            if (picksOn() || liteOn()) fyGlassFill(c, cell, rad);   // the same glass as the categories and the clock capsule
            else if (flatOn()) flatPanel(c, cell, rad, 1 - f);
            else if (clearOn()) clearGlass(c, cell, rad);
            else scene.liquid(c, cell, rad, tone(0xFFFFFFFF, SMOKE), tone(0.55f, 0.5f), tone(0.02f, 0.01f), 12 * k, 8 * k,
                    tone(0.6f, 0.45f), 1 - f);
            if (f > 0.01f) {
                fill.setShader(null);
                fill.setColor(Ui.alpha(0xFFFFFFFF, f));
                c.drawCircle(cell.centerX(), cell.centerY(), rad, fill);
            }
            int iconColor = blend(tone(L_INK, 0xEBFFFFFF), L_INK, f);
            HomeApps.Item button = lightButtons.get(i);
            Symbols.draw(getContext(), c, button.symbol, cell.centerX(), cell.centerY(), 27 * k * s, iconColor);
            if (f > 0.01f) {
                String label = button.label;
                float half = lTip.measureText(label) / 2;
                float x = Math.min(r.centerX(), CONTENT_R * k - half);
                lTip.setAlpha(Math.round(255 * f));
                c.drawText(label, x, r.bottom + (40 + 4 * f) * k, lTip);
            }
        }
        group = G_NONE;
    }

    private boolean moveLight(int dx, int dy) {
        switch (zone) {
            case Z_SHELF:
                // Up from an empty shelf too: move()'s older zones (the hero, the corner capsule) aren't drawn any more.
                if (dy >= 0) return false;
                if (cards.isEmpty()) {
                    zone = Z_TOP;
                    topIndex = picksOn() ? tab : CATS;
                } else {
                    zone = Z_CARDS;   // back to the selected film
                }
                break;
            case Z_CARDS:
                if (dx != 0) {
                    int next = Math.max(0, Math.min(cards.size() - 1, cardIndex + dx));
                    if (next == cardIndex) return true;
                    cardIndex = next;
                } else if (dy < 0) {
                    zone = Z_TOP;
                    topIndex = tab;     // as on Apple TV: moving up to the tabs focuses the selected tab
                } else {
                    zone = Z_SHELF;
                    if (!shelf.isEmpty()) shelfIndex = nearest(tileRects, tileRects.length, cardRects[cardIndex].centerX());
                }
                break;
            case Z_TOP:
                if (dx != 0) {
                    int next = Math.max(picksOn() ? 0 : CATS, Math.min(CATS - 1 + lightButtons.size(), topIndex + dx));
                    if (next == topIndex) return true;
                    topIndex = next;
                    if (topIndex < CATS) selectTab(topIndex);   // like Apple TV tabs: focusing a tab selects it
                } else if (dy > 0) {
                    if (cards.isEmpty()) {
                        zone = Z_SHELF;
                    } else {
                        zone = Z_CARDS;
                    }
                } else {
                    return true;
                }
                break;
            default:
                return false;
        }
        retarget(false);
        click.move();
        return true;
    }

    private static int nearest(RectF[] rects, int count, float x) {
        int best = 0;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < Math.min(count, rects.length); i++) {
            float d = Math.abs(rects[i].centerX() - x);
            if (d < bestDistance) {
                bestDistance = d;
                best = i;
            }
        }
        return best;
    }

    // MARK: - Helpers

    private static float smoothstep(float e0, float e1, float x) {
        float t = Ui.clamp((x - e0) / (e1 - e0));
        return t * t * (3 - 2 * t);
    }

    private static int blend(int a, int b, float f) {
        int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return (Math.round(aa + (ba - aa) * f) << 24) | (Math.round(ar + (br - ar) * f) << 16)
                | (Math.round(ag + (bg - ag) * f) << 8) | Math.round(ab + (bb - ab) * f);
    }
}
