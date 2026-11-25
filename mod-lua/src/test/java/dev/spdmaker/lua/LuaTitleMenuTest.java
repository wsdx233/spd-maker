package dev.spdmaker.lua;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.TitleMenu;
import dev.spdmaker.api.TitleMenuItemSpec;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;

import static org.junit.Assert.*;

public class LuaTitleMenuTest {
    @Test public void rejectsInvalidDeclarations() {
        badEntry("spd.title_menu.message('title', 'body')", "only allowed in menu action callbacks");
        badEntry("spd.title_menu.options('title', 'body', {'a'}, function() end)", "only allowed in menu action callbacks");
        badEntry("spd.title_menu.hide()", "expects 1 arguments");
        badEntry("spd.title_menu.hide('bad::id')", "invalid title item id");
        badEntry("spd.title_menu.add('vanilla:play', {})", "must belong to menu_test");
        badEntry("spd.title_menu.add('a', {label = 'Notes'})", "requires label and on_click");
        badEntry("spd.title_menu.modify('a', {label = 12})", "must be a UTF-8 string");
        badEntry("spd.title_menu.modify('a', {label = 'Bad\\nlabel'})", "contains control characters");
        badEntry("spd.title_menu.modify('a', {on_click = {}})", "must be a Lua function or callable value");
        badEntry("spd.title_menu.modify('a', {icon = {vanilla = 'INFO', item = 12}})", "exactly one");
        badEntry("spd.title_menu.modify('a', {icon = {png = '../bad.png'}})", "invalid resource path");
        badEntry("spd.title_menu.modify('a', {icon = {png = 'bad.txt'}})", "must end in .png");
        badEntry("spd.title_menu.move('a', {section = 'top'})", "section must be primary, grid or corner");
        badEntry("spd.title_menu.move('a', {section = 'grid', priority = 1.5})", "priority must be an integer");
        badEntry("for i=1,1025 do spd.title_menu.hide('a') end", "too many title menu edits");
    }

    @Test public void publishesEditsAndDispatchesOnlyValidLiveActions() throws IOException {
        String messages = "spd.messages('en', 'en.properties')\nspd.messages('zh', 'zh.properties')\n";
        ScriptRuntime.Program initial = compile(messages + String.join("\n",
                "local m = spd.title_menu",
                "local count = 0",
                "local title = {key = 'notes.title', fallback = 'Fallback'}",
                "m.add('field', {label = title, icon = {png = 'notes.png'}, enabled_when = function() return count < 3 end,",
                "    badge = function() if count > 0 then return {text = tostring(count), color = 0x998877} end end,",
                "    on_click = function()",
                "        m.options(title, 'Pick a note', {'First', {key = 'notes.second', fallback = 'Second'}}, function(index)",
                "            count = count + index",
                "            m.message(title, tostring(index))",
                "        end)",
                "    end,",
                "    on_long_click = function() m.message(title, 'Held') end,",
                "})",
                "m.move('field', {section = 'grid', priority = 200, after = 'vanilla:news'})",
                "m.add('sibling', {label = 'Sibling', icon = 'info', on_click = function() end})",
                "m.move('sibling', {section = 'grid', before = 'field'})",
                "m.modify('vanilla:news', {label = setmetatable({}, {__call=function() return 'News ' .. count end}), icon = false, badge = false})",
                "m.replace('vanilla:journal', {label = 'New Journal', on_click = function() end, section = 'corner', icon = {item = 7}})",
                "m.hide('vanilla:support')",
                "m.hide('vanilla:play')",
                "m.add('broken', {label = 'Broken', visible_when = false,",
                "    enabled_when = function() m.message('Bad', 'Read queries cannot open dialogs') return true end,",
                "    on_click = function() m.message('No', '') while true do end end,",
                "    on_long_click = function() m.options('No', '', {[2] = 'Sparse'}, function() end) end,",
                "})",
                "m.add('edit_later', {label = 'Edit later', on_click = function() m.hide('field') end})",
                "m.add('two_dialogs', {label = 'Two dialogs', on_click = function() m.message('No', '') m.message('Not twice', '') end})"));
        assertEquals(Set.of("notes.png", "en.properties", "zh.properties"), initial.requiredResources());

        ResourceSource assets = assets("Notes", "笔记");
        LuaTestRegistry.install("menu_test", initial::register, assets);

        Dialogs dialogs = new Dialogs();
        TitleMenu.installDialogs(dialogs);
        Runnable vanillaPlay = () -> { };
        List<TitleMenuItemSpec> defaults = List.of(
                TitleMenuItemSpec.builder("vanilla:play", vanillaPlay).label("Play").section(TitleMenuItemSpec.Section.PRIMARY).build(),
                vanilla("vanilla:support"), vanilla("vanilla:journal"), vanilla("vanilla:news"));
        List<TitleMenuItemSpec> menu = TitleMenu.resolve(defaults);
        TitleMenuItemSpec field = item(menu, "menu_test:field");
        TitleMenuItemSpec sibling = item(menu, "menu_test:sibling");
        TitleMenuItemSpec news = item(menu, "vanilla:news");
        TitleMenuItemSpec journal = item(menu, "vanilla:journal");
        assertTrue(menu.indexOf(news) < menu.indexOf(field));
        assertTrue(menu.indexOf(sibling) < menu.indexOf(field));
        assertEquals("menu_test:field", sibling.before);
        assertEquals("vanilla:news", field.after);
        assertEquals(200, field.priority);
        assertEquals(TitleMenuItemSpec.Icon.Kind.PNG, field.icon.kind);
        assertEquals("menu_test", field.iconOwner);
        assertEquals("notes.png", field.icon.name);
        assertEquals("INFO", sibling.icon.name);
        assertEquals("New Journal", journal.label.get());
        assertEquals(TitleMenuItemSpec.Section.CORNER, journal.section);
        assertEquals(7, journal.icon.image);
        assertNull(news.icon);
        assertNull(news.badge);
        assertFalse(menu.stream().anyMatch(spec -> spec.id.equals("vanilla:support")));
        assertSame(vanillaPlay, item(menu, "vanilla:play").onClick);
        assertTrue(field.enabledWhen.getAsBoolean());
        assertNull(field.badge.get());
        assertEquals("Notes", field.label.get());

        dialogs.language = "zh";
        assertEquals("笔记", field.label.get());
        field.onClick.run();
        assertEquals("笔记", dialogs.title);
        assertEquals("Pick a note", dialogs.body);
        assertEquals(List.of("First", "第二"), dialogs.choices);
        dialogs.select.accept(2); // Outside the choices; cannot consume the selection.
        assertEquals(1, dialogs.opened);
        dialogs.select.accept(1); // Java 1 becomes Lua 2.
        assertEquals("2", dialogs.body);
        assertEquals("2", field.badge.get().text);
        assertEquals(0x998877, field.badge.get().color);
        assertEquals("News 2", news.label.get());
        dialogs.select.accept(0); // A dialog callback is one-shot.
        assertEquals(2, dialogs.opened);
        field.onLongClick.run();
        assertEquals("Held", dialogs.body);
        assertEquals(3, dialogs.opened);

        TitleMenuItemSpec broken = item(menu, "menu_test:broken");
        assertFalse(broken.visibleWhen.getAsBoolean());
        assertFalse(broken.enabledWhen.getAsBoolean());
        ScriptRuntime.setTimeoutMillis(200);
        try { broken.onClick.run(); }
        finally { ScriptRuntime.setTimeoutMillis(-1); }
        broken.onLongClick.run();
        item(menu, "menu_test:edit_later").onClick.run();
        item(menu, "menu_test:two_dialogs").onClick.run();
        assertEquals("No invalid callback may reach the dialog adapter", 3, dialogs.opened);

        field.onClick.run();
        IntConsumer staleSelection = dialogs.select;
        ScriptRuntime.Program revision = compile(messages + "spd.title_menu.add('new', {label = {key = 'notes.title', fallback = 'Fallback'},"
                + " on_click = function() spd.title_menu.message('New', '') end})");
        assertTrue(initial.sameRegistrations(revision));
        assertFalse(initial.sameRegistrations(compile(messages + "spd.buff('new_buff', 1, 1)")));
        ModContext replacement = ModRuntime.prepareMod("menu_test", revision::register, assets("Updated", "更新"));
        ModRuntime.replacePresentation("menu_test", assets, replacement);
        initial.retireTitleMenu();

        menu = TitleMenu.resolve(defaults);
        assertFalse(menu.stream().anyMatch(spec -> spec.id.equals("menu_test:field")));
        assertTrue(menu.stream().anyMatch(spec -> spec.id.equals("vanilla:support")));
        TitleMenuItemSpec updated = item(menu, "menu_test:new");
        assertEquals("更新", updated.label.get());
        staleSelection.accept(1);
        field.onClick.run();
        field.onLongClick.run();
        assertNull(field.badge.get());
        assertEquals(4, dialogs.opened);
        updated.onClick.run();
        assertEquals("New", dialogs.title);
        assertEquals(5, dialogs.opened);
    }

    private static TitleMenuItemSpec vanilla(String id) {
        return TitleMenuItemSpec.builder(id, () -> { }).label(id).icon(TitleMenuItemSpec.Icon.vanilla("INFO"))
                .badge(() -> new TitleMenuItemSpec.Badge("1", 0xffffff)).build();
    }

    private static TitleMenuItemSpec item(List<TitleMenuItemSpec> menu, String id) {
        return menu.stream().filter(spec -> spec.id.equals(id)).findFirst().orElseThrow(() -> new AssertionError(id));
    }

    private static ResourceSource assets(String english, String chinese) {
        return path -> {
            switch (path) {
                case "en.properties": return new ByteArrayInputStream(bytes("notes.title=" + english + '\n'));
                case "zh.properties": return new ByteArrayInputStream(bytes("notes.title=" + chinese + "\nnotes.second=第二\n"));
                default: throw new IOException(path);
            }
        };
    }

    private static void badEntry(String source, String message) {
        IOException error = assertThrows(IOException.class, () -> compile(source));
        assertTrue(error.getMessage(), error.getMessage().contains(message));
    }

    private static ScriptRuntime.Program compile(String source) throws IOException {
        return ScriptRuntime.compile("menu_test", bytes(source));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /** Captures the scalar boundary to native UI without needing a game process. */
    private static final class Dialogs implements TitleMenu.Dialogs {
        String language = "en", title, body;
        List<String> choices;
        IntConsumer select;
        int opened;

        @Override public String language() { return language; }
        @Override public void message(String title, String body) {
            this.title = title;
            this.body = body;
            opened++;
        }
        @Override public void options(String title, String message, List<String> choices, IntConsumer selected) {
            message(title, message);
            this.choices = choices;
            this.select = selected;
        }
    }
}
