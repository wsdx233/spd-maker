package dev.spdmaker.bridge.ui;

import com.badlogic.gdx.Gdx;
import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.messages.Languages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Archs;
import com.shatteredpixel.shatteredpixeldungeon.ui.ExitButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTextInput;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGame;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Scene;
import com.watabou.utils.RectF;
import dev.spdmaker.lua.LuaMods;
import java.text.DateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

import static dev.spdmaker.bridge.ui.ModsPresentation.*;
import static dev.spdmaker.bridge.ui.ModsWidgets.*;
import static dev.spdmaker.bridge.ui.PlatformHostBridge.*;

/** Native title-screen management center. The host owns storage, trust enforcement and restarts. */
public final class ModsScene extends PixelScene {
    // libGDX recreates the scene when the picker changes the surface size.
    // The result and trust decision belong to the import, not to that scene instance.
    private static FileImport pendingImport;

    private static final class FileImport {
        final boolean pack;
        boolean ready;
        Import candidate;
        Exception error;

        FileImport(boolean pack) { this.pack = pack; }

        void discard() {
            if (candidate != null) candidate.decide(false, (ignored, failure) -> { });
        }
    }

    @Override public void create() {
        super.create();
        uiCamera.visible = false;
        Camera camera = Camera.main;
        Archs walls = new Archs();
        walls.setRect(0, 0, camera.width, camera.height);
        add(walls);

        RectF insets = getCommonInsets();
        int safeWidth = (int)(camera.width - insets.left - insets.right);
        int safeHeight = (int)(camera.height - insets.top - insets.bottom);
        int width = panelWidth(safeWidth);
        Station station = new Station(this, true, align(insets.left + (safeWidth - width) / 2f),
                align(insets.top), width, safeHeight - GAP);
        add(station);
        ExitButton exit = new ExitButton() {
            @Override protected void onClick() { ModsScene.this.onBackPressed(); }
        };
        exit.setRect(camera.width - insets.right - exit.width(), insets.top, exit.width(), exit.height());
        add(exit);
        station.refresh();
        fadeIn();
    }

    @Override protected void onBackPressed() {
        FileImport previous = pendingImport;
        pendingImport = null;
        if (previous != null) previous.discard();
        ShatteredPixelDungeon.switchNoFade(TitleScene.class);
    }

    public static int addDevPauseControl(WndGame window, int width, int height) {
        if (!LuaMods.development()) return height;
        StyledButton console = new StyledButton(Chrome.Type.GREY_BUTTON_TR,
                Messages.lang() == Languages.CHI_SMPL ? "Lua 控制台" : "Lua Console") {
            @Override protected void onClick() { window.hide(); openDevWindow(); }
        };
        console.icon(Icons.PREFS.get());
        window.add(console);
        console.setRect(0, height + 3, width, 20);
        return height + 23;
    }

    /** Pause-menu counterpart of the Dev tab; closing it returns to the current run. */
    public static void openDevWindow() {
        Scene scene = Game.scene();
        if (!(scene instanceof GameScene) || Game.switchingScene()) return;
        int width = dialogWidth();
        int height = Math.min(166, dialogHeight());
        Window window = new Window(width, height);
        Station station = new Station(scene, false, 0, 0, width, height);
        station.close = window::hide;
        window.add(station);
        GameScene.show(window);
        station.refresh();
    }

    private enum Tab {
        MODS("mods"), INSTANCES("instances"), DEV("dev");
        final String key;
        Tab(String key) { this.key = key; }
    }

    private static final class Station extends Group {
        private final Scene owner;
        private final boolean full;
        private final PlatformHostBridge host = Host.current();
        private final float x, y;
        private final int width, height;
        private final int pageHeight;
        private final int pageTop;
        private final float[] scroll = new float[3];
        private final StyledButton[] tabs = new StyledButton[3];
        private Group footer;
        private Snapshot snapshot;
        private Exception loadError;
        private ScrollPane page;
        private Tab selected;
        private String[] notices = new String[0];
        private int luaCount;
        private long lastReload;
        private boolean luaDevelopment;
        private float nextTick;
        private boolean closed;
        private Window importDialog;
        private FileImport shownImport;
        private Runnable close;

        Station(Scene owner, boolean full, float x, float y, int width, int height) {
            this.owner = owner;
            this.full = full;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            pageTop = ModsPresentation.pageTop(full);
            pageHeight = ModsPresentation.pageHeight(height, full);
            selected = full ? Tab.MODS : Tab.DEV;
            RenderedTextBlock title = label(this, text(full ? "title" : "dev"), 11, Window.TITLE_COLOR,
                    x, y + 4, width);
            title.setPos(align(x + (width - title.width()) / 2f), title.top());
            if (full) {
                for (Tab tab : Tab.values()) {
                    int index = tab.ordinal();
                    tabs[index] = button(this, text(tab.key), text(tab.key), null, () -> select(tab),
                            x + columnEdge(width, index, 3), y + HEADER, columnWidth(width, index, 3), TABS);
                }
            }
        }

        private boolean live() { return !closed && Game.scene() == owner && !Game.switchingScene(); }

        @Override public void destroy() {
            closed = true;
            super.destroy();
        }

        @Override public void update() {
            super.update();
            if (full && live()) {
                if (pendingImport != null) presentImport(pendingImport);
                else if (shownImport != null) {
                    shownImport = null;
                    importDialog = null;
                }
            }
            if (selected == Tab.DEV && (nextTick -= Game.elapsed) <= 0) {
                nextTick = .4f;
                if (updateLua()) render(true);
            }
        }

        private boolean updateLua() {
            String[] latest = LuaMods.notices();
            int count = LuaMods.activeCount();
            long stamp = LuaMods.lastReloadMillis();
            boolean development = LuaMods.development();
            boolean changed = !Arrays.equals(latest, notices) || count != luaCount || stamp != lastReload
                    || luaDevelopment != development;
            notices = latest;
            luaCount = count;
            lastReload = stamp;
            luaDevelopment = development;
            return changed;
        }

        void refresh() {
            updateLua();
            render(true);
            host.snapshot((data, error) -> {
                if (!live()) return;
                snapshot = data;
                loadError = error != null ? error : data == null ? new IllegalStateException() : null;
                render(true);
            });
        }

        private void select(Tab tab) {
            if (tab == selected) return;
            rememberScroll();
            selected = tab;
            if (tab == Tab.DEV) updateLua();
            render(false);
        }

        private void rememberScroll() {
            if (page != null) scroll[selected.ordinal()] = page.content().camera.scroll.y;
        }

        private void render(boolean remember) {
            if (remember) rememberScroll();
            if (page != null) {
                erase(page);
                page.destroy();
            }
            if (footer != null) {
                erase(footer);
                footer.destroy();
            }
            footer = new Group();
            add(footer);
            for (Tab tab : Tab.values()) {
                StyledButton button = tabs[tab.ordinal()];
                if (button != null) button.textColor(tab == selected ? Window.TITLE_COLOR : MUTED);
            }
            Body body = new Body(width);
            if (snapshot == null && selected != Tab.DEV) {
                body.note(text(loadError == null ? "loading" : "load_error"), loadError == null ? MUTED : ERROR);
                if (loadError != null) body.note(errorDetail(loadError), MUTED);
                toolbar("retry", null, this::refresh, null, null, null);
            } else {
                switch (selected) {
                    case MODS: mods(body); break;
                    case INSTANCES: instances(body); break;
                    case DEV: dev(body); break;
                }
            }
            page = body.pane(this, x, y + pageTop, pageHeight);
            page.scrollTo(0, scroll[selected.ordinal()]);
        }

        private void toolbar(String first, Icons icon, Runnable action, String second, Icons icon2, Runnable action2) {
            int count = second == null ? 1 : 2;
            float bottom = y + height - BUTTON;
            button(footer, text(first), text(first), icon, action, x, bottom, columnWidth(width, 0, count), BUTTON);
            if (second != null) button(footer, text(second), text(second), icon2, action2,
                    x + columnEdge(width, 1, count), bottom, columnWidth(width, 1, count), BUTTON);
        }

        private void mods(Body body) {
            if (host.multiplayerBlocked()) body.note(text("multiplayer_blocked"), WARNING);
            if (snapshot.mods.isEmpty()) body.note(text("empty_mods"), MUTED);
            for (Mod mod : snapshot.mods) {
                float top = body.pos;
                boolean manageable = host.managesInstances();
                int textWidth = body.inner - 30 - (manageable ? 49 : 0);
                int tint = mod.kind == Kind.LUA ? OK : mod.kind == Kind.JAVA ? 0xa4c4d8 : WARNING;
                Icons type = mod.kind == Kind.LUA ? Icons.SCROLL_COLOR : mod.kind == Kind.JAVA ? Icons.CUBE_CODE : Icons.WARNING;
                icon(body, type, 6, top + 6, tint);
                RenderedTextBlock name = label(body, displayName(mod.name, mod.id), 8, Window.WHITE, 26, top + 4, textWidth);
                float pos = name.bottom() + 2;
                if (mod.version != null && !mod.version.isEmpty()) {
                    pos = label(body, text("version", mod.version), 6, MUTED, 26, pos, textWidth).bottom() + 2;
                }
                String kind = text(mod.kind == Kind.LUA ? "kind_lua" : mod.kind == Kind.JAVA ? "kind_java" : "kind_mixin");
                RenderedTextBlock badge = label(body, kind, 6, tint, 29, pos + 2, textWidth - 6);
                // The badge patch is behind its text but above the card, which is added last to the back.
                background(body, Chrome.Type.TOAST_TR_HEAVY, 26, pos, (int)Math.ceil(badge.width()) + 6,
                        (int)Math.ceil(badge.height()) + 4);
                RenderedTextBlock status = label(body, text(mod.enabled ? "on" : "off"), 6,
                        mod.enabled ? OK : MUTED, 26, badge.bottom() + 4, textWidth);
                if (manageable) {
                    body.rowButton("", text(mod.enabled ? "disable_mod" : "enable_mod", mod.id),
                            mod.enabled ? Icons.CHECKED : Icons.UNCHECKED,
                            () -> change(mod, !mod.enabled, false), body.inner - 48, top + 5, 20, 20);
                    body.rowButton("", text("delete_mod", mod.id), Icons.CLOSE, () -> confirmDelete(mod),
                            body.inner - 25, top + 5, 20, 20);
                }
                body.pos = Math.max(top + 31, status.bottom() + 5);
                body.card(top, Chrome.Type.TOAST_TR);
            }
            boolean local = host.managesInstances();
            toolbar(local ? "import_mod" : "open_folder", null, local ? () -> choose(false) : this::openFolder,
                    "reload", null, this::reload);
        }

        private void instances(Body body) {
            Instance active = null;
            for (Instance row : snapshot.instances) if (row.id.equals(snapshot.active)) active = row;
            float top = body.pos;
            float pos = label(body, text("active_instance"), 8, Window.TITLE_COLOR, 6, top + 5, body.inner - 12).bottom() + 3;
            if (active != null) pos = instanceText(body, active, true, pos, body.inner - 12);
            else pos = label(body, displayName(snapshot.active, text("no_active")), 8, Window.WHITE,
                    6, pos, body.inner - 12).bottom() + 3;
            long mounted = snapshot.mods.stream().filter(row -> row.enabled).count();
            pos = label(body, text("mounted", mounted), 7, MUTED, 6, pos, body.inner - 12).bottom() + 3;
            if (snapshot.path != null && !snapshot.path.isEmpty()) {
                pos = label(body, text("instance_path"), 7, MUTED, 6, pos, body.inner - 12).bottom() + 2;
                pos = label(body, snapshot.path, 7, Window.WHITE, 6, pos, body.inner - 12).bottom() + 3;
            }
            body.pos = pos + 3;
            body.card(top, Chrome.Type.TOAST_TR_HEAVY);
            boolean manage = host.managesInstances();
            if (snapshot.instances.isEmpty()) body.note(text("empty_instances"), MUTED);
            for (Instance row : snapshot.instances) {
                boolean current = row.id.equals(snapshot.active);
                boolean showSwitch = manage && !current;
                top = body.pos;
                pos = instanceText(body, row, current, top + 5, body.inner - (showSwitch ? 57 : 12));
                if (showSwitch) {
                    body.rowButton(text("switch"), text("switch_to", row.id), null, () -> switchTo(row),
                            body.inner - 48, top + 5, 43, 20);
                }
                body.pos = Math.max(top + 30, pos + 2);
                body.card(top, Chrome.Type.TOAST_TR);
            }
            if (manage) toolbar("create", null, this::createInstance, "import_pack", null, () -> choose(true));
            else toolbar("refresh", null, this::refresh, null, null, null);
        }

        private float instanceText(Body body, Instance row, boolean current, float pos, int width) {
            pos = label(body, displayName(row.name, row.id), 8, Window.WHITE, 6, pos, width).bottom() + 2;
            pos = label(body, text("instance_id", row.id), 7, MUTED, 6, pos, width).bottom() + 2;
            pos = label(body, text("save_count", row.saves), 7, MUTED, 6, pos, width).bottom() + 2;
            if (current) pos = label(body, text("active_badge"), 7, OK, 6, pos, width).bottom() + 2;
            return pos;
        }

        private void dev(Body body) {
            float top = body.pos;
            int inner = body.inner - 12;
            float pos = label(body, text("loaded_lua", luaCount), 8, Window.TITLE_COLOR, 6, top + 5, inner).bottom() + 3;
            String time = lastReload <= 0 ? text("never") : DateFormat.getDateTimeInstance(DateFormat.SHORT,
                    DateFormat.SHORT, Messages.locale()).format(new Date(lastReload));
            pos = label(body, text("last_reload", time), 7, MUTED, 6, pos, inner).bottom() + 2;
            pos = label(body, text(luaDevelopment ? "push_runtime_on" : "push_runtime_off"), 7,
                    luaDevelopment ? OK : MUTED, 6, pos, inner).bottom() + 2;
            if (host.managesInstances()) {
                Push push = snapshot == null ? null : snapshot.push;
                String status;
                if (push == null) status = text(loadError == null ? "loading" : "load_error");
                else if (!push.enabled) status = text("push_inactive");
                else {
                    String address = push.bind.contains(":") ? "[" + push.bind + "]" : push.bind;
                    status = text("push_address", address + ":" + push.port);
                }
                pos = label(body, status, 7, push != null && push.enabled ? OK : MUTED, 6, pos, inner).bottom() + 4;
                if (push != null || loadError != null) {
                    String key = push == null ? "retry" : "push_edit";
                    body.rowButton(text(key), text(key), Icons.PREFS,
                            push == null ? this::refresh : () -> editPush(push), 6, pos, inner, BUTTON);
                    pos += BUTTON + 2;
                }
            } else {
                pos = label(body, text("push_unavailable"), 7, MUTED, 6, pos, inner).bottom() + 2;
            }
            body.pos = pos + 4;
            body.card(top, Chrome.Type.TOAST_TR_HEAVY);
            top = body.pos;
            pos = label(body, text("logs"), 8, Window.TITLE_COLOR, 6, top + 5, inner).bottom() + 4;
            if (notices.length == 0) pos = label(body, text("no_logs"), 7, MUTED, 6, pos, inner).bottom() + 3;
            for (int i = notices.length - 1; i >= 0; i--) {
                String notice = notices[i];
                pos = label(body, localNotice(notice), 7, noticeColor(notice), 6, pos, inner).bottom() + 4;
            }
            body.pos = pos + 2;
            body.card(top, Chrome.Type.TOAST_TR);
            if (full) toolbar("reload", null, this::reload, "clear_logs", null, this::clearLogs);
            else {
                devAction(0, "reload", this::reload);
                devAction(1, "clear_logs", this::clearLogs);
                devAction(2, "close", close);
            }
        }

        private void devAction(int column, String key, Runnable action) {
            button(footer, text(key), text(key), null, action, x + columnEdge(width, column, 3),
                    y + height - BUTTON, columnWidth(width, column, 3), BUTTON);
        }

        private static String localNotice(String notice) {
            if (notice.equals("Warning: Lua reload is paused while hosting a room.")) return text("log_room_pinned");
            if (notice.startsWith("Error:")) return text("log_error", notice.substring(6).trim());
            if (notice.startsWith("Warning:")) return text("log_warning", notice.substring(8).trim());
            if (notice.startsWith("Warn:")) return text("log_warning", notice.substring(5).trim());
            if (notice.startsWith("Reloaded ")) {
                int revision = notice.lastIndexOf(" (revision ");
                if (revision >= 9 && notice.endsWith(")")) {
                    return text("log_reloaded_revision", notice.substring(9, revision),
                            notice.substring(revision + 11, notice.length() - 1));
                }
                return text("log_reloaded", notice.substring(9));
            }
            String updated = "Updated active Lua mods (";
            if (notice.startsWith(updated) && notice.endsWith(")")) {
                return text("log_rescanned", notice.substring(updated.length(), notice.length() - 1));
            }
            if (notice.equals("No Lua scripts to reload")) return text("log_no_scripts");
            String unchanged = "No script or resource changes: ";
            if (notice.startsWith(unchanged)) return text("log_no_changes", notice.substring(unchanged.length()));
            return notice;
        }

        private void clearLogs() {
            LuaMods.clearNotices();
            updateLua();
            render(true);
        }

        private void reload() {
            LuaMods.reloadAll();
            select(Tab.DEV);
            message("dev", text("reload_started"), Window.TITLE_COLOR);
        }

        private void openFolder() {
            this.<Void>run("open_folder", "opening_folder", host::openModsFolder, (ignored, error) -> {
                if (error != null) failure(error);
                else message("mods", text("folder_opened"), OK);
            });
        }

        private void choose(boolean pack) {
            if (pendingImport != null) return;
            FileImport request = new FileImport(pack);
            pendingImport = request;
            presentImport(request);
            host.choose(pack, (candidate, error) -> {
                request.candidate = candidate;
                if (pendingImport != request) request.discard();
                else {
                    request.error = error;
                    request.ready = true;
                }
            });
        }

        private void presentImport(FileImport request) {
            if (shownImport != request) {
                shownImport = request;
                select(request.pack ? Tab.INSTANCES : Tab.MODS);
                importDialog = new Progress(text(request.pack ? "choose_pack" : "choose_mod"), text("inspecting"));
                show(importDialog);
            }
            if (!request.ready || importDialog instanceof Choice) return;
            importDialog.hide();
            importDialog = null;
            if (request.error != null || request.candidate == null) {
                pendingImport = null;
                if (request.error != null) failure(request.error);
                return;
            }
            Import candidate = request.candidate;
            List<String> executable = candidate.executable();
            if (executable.isEmpty()) {
                pendingImport = null;
                install(candidate);
            } else {
                String warning = text("trust_message");
                if (candidate.includesMixins()) warning += "\n\n" + text("trust_mixins");
                importDialog = new Choice(text("trust_title"), warning, executable, ERROR,
                        text("trust_install"), () -> {
                            pendingImport = null;
                            install(candidate);
                        }, text("reject"), () -> {
                            pendingImport = null;
                            request.discard();
                        }, false);
                show(importDialog);
            }
        }

        private void install(Import candidate) {
            run("mods", "installing", reply -> candidate.decide(true, reply),
                    (Restart restart, Exception error) -> changed(restart, error, "import_done"));
        }

        private void confirmDelete(Mod mod) {
            confirm("delete_title", text("delete_message", displayName(mod.name, mod.id)), "delete",
                    () -> change(mod, mod.enabled, true));
        }

        private void change(Mod row, boolean enabled, boolean delete) {
            run("mods", "changing", reply -> host.change(row, enabled, delete, reply),
                    (Restart restart, Exception error) -> changed(restart, error, "operation_done"));
        }

        private void createInstance() {
            input("create_id", "create_id_hint", "", 64, "continue", value -> {
                String id = value.trim();
                if (!validId(id)) {
                    message("create_id", text("create_id_error"), ERROR);
                    return;
                }
                input("create_name", "create_name_hint", "", 64, "create", value2 -> {
                    String label = value2.trim();
                    this.<Void>run("create", "creating", reply -> host.create(id, label.isEmpty() ? id : label, reply),
                            (ignored, error) -> changed(null, error, "created"));
                });
            });
        }

        private void switchTo(Instance row) {
            confirm("switch_title", text("switch_message", displayName(row.name, row.id)), "switch", () ->
                    run("instances", "preparing", reply -> host.prepareSwitch(row.id, reply),
                            (Restart restart, Exception error) -> changed(restart, error, "operation_done")));
        }

        private void changed(Restart restart, Exception error, String done) {
            if (error != null) { refresh(); failure(error); }
            else if (restart != null) restart(restart, false);
            else { refresh(); message(selected.key, text(done), OK); }
        }

        private void restart(Restart restart, boolean failed) {
            show(new Choice(text("restart_title"), text(failed ? "restart_failed" : "restart_message"),
                    Collections.emptyList(), failed ? ERROR : Window.TITLE_COLOR, text("restart_now"), () -> {
                        try { restart.restart(); }
                        catch (RuntimeException e) { restart(restart, true); }
                    }, null, null, true));
        }

        private void editPush(Push push) {
            show(new PushDialog(push, this::show, this::savePush));
        }

        private void savePush(Push push, String key) {
            this.<Void>run("push_title", "push_saving", reply -> host.setPush(push, key, reply), (value, error) -> {
                if (error != null) {
                    // A platform validation exception is not a safe place to get user-visible key-field details.
                    message("push_title", text("push_save_error"), ERROR);
                } else {
                    refresh();
                    message("push_title", text("push_saved"), OK);
                }
            });
        }

        private <T> void run(String title, String detail, Consumer<Reply<T>> action, Reply<T> result) {
            Progress progress = new Progress(text(title), text(detail));
            show(progress);
            action.accept((value, error) -> {
                if (!live()) return;
                progress.hide();
                result.done(value, error);
            });
        }

        private void show(Window dialog) {
            if (live()) owner.addToFront(dialog);
            else dialog.destroy();
        }

        private void confirm(String title, String detail, String accept, Runnable action) {
            show(new Choice(text(title), detail, Collections.emptyList(), WARNING,
                    text(accept), action, text("cancel"), null, false));
        }

        private void message(String title, String body, int color) {
            show(new Choice(text(title), body, Collections.emptyList(), color, text("close"), null, null, null, false));
        }

        private void failure(Exception error) { message("error_title", errorDetail(error), ERROR); }

        private void input(String title, String description, String value, int maxLength, String accept, Consumer<String> use) {
            show(new WndTextInput(text(title), text(description), value, maxLength, false, text(accept), text("cancel")) {
                @Override public void onSelect(boolean positive, String result) {
                    if (positive) Gdx.app.postRunnable(() -> { if (live()) use.accept(result); });
                }
                @Override public void onBackPressed() { hide(); }
            });
        }
    }

    private static String displayName(String name, String fallback) {
        return name == null || name.isEmpty() ? fallback : name;
    }

    private static String errorDetail(Exception error) {
        String detail = error.getMessage();
        if (detail == null || detail.isEmpty()) return text("unknown_error");
        return detail.substring(0, Math.min(detail.length(), 800)).replaceAll("\\p{Cntrl}", " ");
    }
}
