package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KingsCrown;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfEnchantment;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfAugmentation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.ItemButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.IconTitle;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseAbility;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseSubclass;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndInfoArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndInfoItem;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndInfoSubclass;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndSadGhost;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTitledMessage;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndUpgrade;
import dev.spdmaker.bridge.NativeClassPrompt;
import dev.spdmaker.bridge.NativeDivination;
import dev.spdmaker.bridge.NativeGhostOutfit;
import dev.spdmaker.bridge.NativeTradePrompt;
import dev.spdmaker.bridge.NativeUpgradePrompt;
import dev.spdmaker.bridge.RoomPrompts;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RegisteredRecipe;
import dev.spdmaker.bridge.RoomAlchemy;
import com.watabou.noosa.Game;
import com.watabou.noosa.Scene;

import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;

/** Displays a server-owned choice with native widgets; all validation and callbacks stay on the server. */
final class NativePromptView {
    static final int INVENTORY_PANE = -1;
    private static final long OPENER_LIFETIME = TimeUnit.MILLISECONDS.toNanos(Wire.WAIT_ME_MILLIS + Wire.DECISION_MILLIS);

    private static final class SlotRequest {
        final Scene scene = Game.scene();
        final Level level = Dungeon.level;
        final long opened = System.nanoTime();
        final int slot, itemId, nonce;
        int sentRound;
        final String action;
        final Wire.Prompt replaced;
        Wire.Prompt grant;
        int repeatTarget;

        SlotRequest(int slot, int itemId, String action, int nonce, Wire.Prompt replaced) {
            this.replaced = replaced;
            this.slot = slot;
            this.itemId = itemId;
            this.action = action;
            this.nonce = nonce;
        }
    }

    private final RoomClient client;
    private final NativeMirror mirror;
    private Wire.Prompt displayed;
    private CellSelector.Listener cellSelector;
    private SlotRequest slotRequest;
    private int nextNonce;
    private boolean mirrorCurrent;
    private Window window;
    private RewardDetail rewardDetail;
    private Window enchantmentDetail;
    private NativeClassPrompt progression;
    private Wire.Prompt randomResult;
    private WndBag.ItemSelector itemSelector;
    private boolean answered;
    private Wire.Alchemy lastWorkbench, renderedWorkbench;
    private boolean renderedChoosing;
    private boolean renderedAlchemy;

    NativePromptView(RoomClient client, NativeMirror mirror) {
        this.client = client;
        this.mirror = mirror;
    }

    void sync(boolean mirrorCurrent) { sync(false, mirrorCurrent); }

    void syncAlchemy(AlchemyScene scene) {
        sync(true, true);
        if (displayed != null && displayed.kind == Wire.PromptKind.ALCHEMY) lastWorkbench = displayed.alchemy;
        boolean choosing = displayed != null && displayed.kind == Wire.PromptKind.ALCHEMY && !answered;
        if (renderedAlchemy && lastWorkbench == renderedWorkbench && choosing == renderedChoosing) return;
        renderedAlchemy = true;
        renderedWorkbench = lastWorkbench;
        renderedChoosing = choosing;
        List<Item> inputs = new ArrayList<>(3), outputs = new ArrayList<>(3);
        List<Integer> costs = new ArrayList<>(3);
        if (lastWorkbench != null) {
            for (Wire.AlchemyItem input : lastWorkbench.inputs) inputs.add(displayItem(input));
            for (Wire.AlchemyOutput output : lastWorkbench.outputs) {
                outputs.add(displayItem(output.item));
                costs.add(output.cost);
            }
        }
        ((NativePlay.AlchemyAccess) scene).roomWorkbench(inputs, outputs, costs,
                lastWorkbench == null ? Dungeon.energy : lastWorkbench.energy,
                lastWorkbench == null ? -1 : lastWorkbench.toolkitEnergy,
                lastWorkbench != null && lastWorkbench.canRepeat, choosing);
    }

    private void sync(boolean alchemy, boolean mirrorCurrent) {
        this.mirrorCurrent = mirrorCurrent;
        if (!alchemy && mirrorCurrent) showRandomResult();
        Wire.Prompt prompt = client.deciding() ? client.prompt() : null;
        if (prompt != null && prompt.kind.alchemy() != alchemy) prompt = null;
        syncSlotGrant(prompt, mirrorCurrent);
        if (prompt != null && !canPresent(prompt)) {
            if (displayed != prompt || prompt.kind == Wire.PromptKind.CELL
                    || prompt.kind == Wire.PromptKind.OPTIONS) closeDisplayed();
            return;
        }
        if (displayed == prompt && (cellSelector == null || NativePlay.hasCellSelector(cellSelector))) {
            refreshSlotTargeting();
            return;
        }
        closeDisplayed();
        if (prompt == null) return;
        final Wire.Prompt shown = prompt;
        displayed = prompt;
        switch (prompt.kind) {
            case CELL:
                cellSelector = new CellSelector.Listener() {
                    @Override public void onSelect(Integer cell) { cellResponse(shown, cell); }
                    @Override public String prompt() { return shown.title; }
                };
                GameScene.selectCell(cellSelector);
                refreshSlotTargeting();
                break;
            case ITEM:
            case ALCHEMY_ITEM:
                Set<Integer> eligible = new HashSet<>(prompt.itemIds);
                String itemTitle = RoomMessages.promptTitle(shown.title);
                itemSelector = new WndBag.ItemSelector() {
                    @Override public String textPrompt() { return itemTitle; }
                    @Override public Class<? extends Bag> preferredBag() { return Belongings.Backpack.class; }
                    @Override public boolean itemSelectable(Item item) { return eligible.contains(mirror.itemId(item)); }
                    @Override public void onSelect(Item item) {
                        int id = item == null ? 0 : mirror.itemId(item);
                        if (item == null || eligible.contains(id)) respond(shown, id);
                    }
                };
                window = WndBag.getBag(itemSelector);
                show(window, alchemy);
                break;
            case OPTIONS:
            case ALCHEMY_OPTIONS:
                window = new WndOptions(RoomMessages.promptTitle(prompt.title), RoomMessages.promptBody(prompt.body),
                        RoomMessages.promptOptions(prompt.options)) {
                    @Override protected void onSelect(int index) { respond(shown, index + 1); }
                    @Override public void onBackPressed() {
                        respond(shown, 0);
                        hide();
                    }
                };
                show(window, alchemy);
                break;
            case ENCHANTMENT:
                showEnchantment(prompt);
                break;
            case SUBCLASS:
            case ABILITY:
                if (randomResult == prompt) randomResult = null;
                if (!showProgression(prompt)) displayed = null; // Wait for the matching mirror item.
                break;
            case BUY:
            case SELL:
                showTrade(prompt);
                break;
            case UPGRADE:
                if (!showUpgrade(prompt)) displayed = null;
                break;
            case AUGMENT:
                if (!showAugment(prompt)) displayed = null;
                break;
            case GHOST_OUTFIT:
                Item rose = mirroredSource(prompt);
                if (!(rose instanceof DriedRose)) displayed = null;
                else {
                    window = NativeGhostOutfit.open((DriedRose) rose, target -> respond(shown, target));
                    GameScene.show(window);
                }
                break;
            case REWARD:
                showReward(prompt);
                break;
            case DIVINATION:
                ArrayList<Item> discoveries = new ArrayList<>(prompt.divination.items.size());
                for (Wire.Discovery item : prompt.divination.items) {
                    String title = item.titleKey.isEmpty() ? Messages.NO_TEXT_FOUND : Messages.get(item.titleKey);
                    discoveries.add(new DisplayItem(item.image, 1, Messages.NO_TEXT_FOUND.equals(title) ? item.title : title, ""));
                }
                window = NativeDivination.open(prompt.divination.scrollImage, discoveries, () -> respond(shown, 0));
                GameScene.show(window);
                break;
            case GIFT_QUANTITY:
                if (!showGiftQuantity(prompt)) displayed = null;
                break;
            case ALCHEMY: break;
            default: throw new IllegalArgumentException("Missing remote prompt kind");
        }
    }

    void quickslot(int slot, Item item, String action, IntConsumer submit) {
        Wire.Snapshot view = client.snapshot();
        int id = mirror.itemId(item);
        if (view == null || !client.deciding() || id <= 0) return;
        Wire.Prompt prompt = client.prompt();
        SlotRequest request = slotRequest;
        boolean sameSlot = request != null && validSlotRequest(request) && currentSlot(request)
                && request.slot == slot && request.itemId == id && request.action.equals(action);
        if (prompt != null) {
            if (sameSlot && prompt.kind == Wire.PromptKind.CELL && prompt.openerId == request.nonce) {
                if (!mirrorCurrent || displayed != prompt) queueAutoAim(request);
                else if (!aim(prompt, request) && !GameScene.interfaceBlockingHero() && NativePlay.hasCellSelector(cellSelector)) {
                    GameScene.cancelCellSelector(); // Native behaviour when there is no usable last target.
                }
                return;
            }
            // Allow switching directly from an open aiming prompt to another targeting quickslot item.
            if (prompt.kind != Wire.PromptKind.CELL || !NativePlay.opensItemAim(item, action)) return;
        }
        if (sameSlot && request.grant == null && (request.sentRound == 0 || request.sentRound == view.round || !mirrorCurrent)) {
            queueAutoAim(request);
            return;
        }
        if (nextNonce == Integer.MAX_VALUE) nextNonce = 0;
        slotRequest = new SlotRequest(slot, id, action, ++nextNonce, prompt);
        submit.accept(nextNonce);
    }

    /** A buffered opener must still belong to this view when it is actually sent. */
    boolean startQuickslot(int nonce) {
        SlotRequest request = slotRequest;
        Wire.Prompt current = client.prompt();
        if (request == null || request.nonce != nonce || request.sentRound != 0 || !validSlotRequest(request)
                || !currentSlot(request) || !client.deciding()
                || (current != null && current.kind != Wire.PromptKind.CELL)) return false;
        request.sentRound = client.snapshot().round;
        return true;
    }

    private boolean validSlotRequest(SlotRequest request) {
        return client.joined() && !Game.switchingScene() && Game.scene() == request.scene && Dungeon.level == request.level
                && (request.sentRound == 0 || client.quickslotInFlight(request.nonce))
                && (request.grant != null || System.nanoTime() - request.opened < OPENER_LIFETIME);
    }

    private Item boundItem(SlotRequest request) {
        return request.slot == INVENTORY_PANE ? mirroredItem(request.itemId) : Dungeon.quickslot.getItem(request.slot);
    }

    private boolean currentSlot(SlotRequest request) {
        if (Dungeon.hero == null || !Dungeon.hero.isAlive()) return false;
        Item bound = boundItem(request);
        return bound != null && bound.quantity() > 0 && request.itemId == mirror.itemId(bound)
                && (!Dungeon.hero.belongings.lostInventory() || bound.keptThroughLostInventory());
    }

    private void syncSlotGrant(Wire.Prompt prompt, boolean mirrorCurrent) {
        SlotRequest request = slotRequest;
        if (request == null) return;
        if (!validSlotRequest(request) || (mirrorCurrent && !currentSlot(request))) {
            clearSlotRequest();
        } else if (prompt == null) {
            if (request.grant != null) clearSlotRequest();
        } else if (request.sentRound != 0 && prompt.kind == Wire.PromptKind.CELL && request.nonce == prompt.openerId
                && (request.grant == null || request.grant == prompt)) {
            request.grant = prompt;
        } else if (prompt != request.replaced || request.grant != null) {
            clearSlotRequest();
        }
    }

    private void queueAutoAim(SlotRequest request) {
        Char target = QuickSlotButton.lastTarget;
        request.repeatTarget = NativePlay.validTarget(target) ? NativePlay.projectedActorId(target) : 0;
    }

    private void refreshSlotTargeting() {
        SlotRequest request = slotRequest;
        if (request == null || displayed == null || request.grant != displayed || !canRespond(displayed)
                || !validSlotRequest(request) || !NativePlay.hasCellSelector(cellSelector) || !currentSlot(request)) return;
        if (request.slot != INVENTORY_PANE && NativePlay.validTarget(QuickSlotButton.lastTarget)) {
            if (QuickSlotButton.targetingSlot != request.slot) QuickSlotButton.useTargeting(request.slot);
        } else {
            QuickSlotButton.cancel();
        }
        if (request.repeatTarget != 0 && !GameScene.interfaceBlockingHero()) {
            int target = request.repeatTarget;
            request.repeatTarget = 0;
            if (target == NativePlay.projectedActorId(QuickSlotButton.lastTarget)) aim(displayed, request);
        }
    }

    private boolean aim(Wire.Prompt prompt, SlotRequest request) {
        Char target = QuickSlotButton.lastTarget;
        if (request.grant != prompt || !canRespond(prompt) || !NativePlay.hasCellSelector(cellSelector) || !Dungeon.hero.ready
                || GameScene.interfaceBlockingHero() || !NativePlay.validTarget(target) || !currentSlot(request)) return false;
        int cell = QuickSlotButton.autoAim(target, boundItem(request));
        if (cell < 0) return false; // No reachable line to this actor; never fire a speculative shot.
        GameScene.handleCell(cell);
        return true;
    }

    private void cellResponse(Wire.Prompt prompt, Integer cell) {
        if (!canRespond(prompt) || (cell != null && (cell < 0 || cell >= Dungeon.level.length()))) return;
        SlotRequest request = slotRequest;
        if (cell != null && request != null && request.grant == prompt && currentSlot(request)) {
            Char target = Actor.findChar(cell);
            if (!NativePlay.validTarget(target)) {
                target = Actor.findChar(boundItem(request).targetingPos(Dungeon.hero, cell));
            }
            NativePlay.rememberTarget(target);
        }
        respond(prompt, cell == null ? 0 : cell + 1);
    }

    private void clearSlotRequest() {
        slotRequest = null;
        QuickSlotButton.cancel();
    }

    private static void show(Window window, boolean alchemy) {
        if (alchemy) Game.scene().addToFront(window);
        else GameScene.show(window);
    }

    private boolean showAugment(Wire.Prompt prompt) {
        Item target = mirroredItem(prompt.sourceId);
        if (!(target instanceof Weapon || target instanceof Armor)) return false;
        // The game's own WndAugment builds the relevant buttons and text. Its anonymous
        // buttons call these methods on the enclosing stone; no local action is executed.
        StoneOfAugmentation view = new StoneOfAugmentation() {
            @Override public void apply(Weapon item, Weapon.Augment augment) { respond(prompt, augment.ordinal() + 1); }
            @Override public void apply(Armor item, Armor.Augment augment) { respond(prompt, augment.ordinal() + 1); }
            @Override protected void activate(int cell) { respond(prompt, 0); }
        };
        window = view.new WndAugment(target);
        GameScene.show(window);
        return true;
    }

    void alchemyAction(int target) {
        Wire.Prompt prompt = displayed;
        if (prompt == null || prompt.kind != Wire.PromptKind.ALCHEMY) return;
        Wire.Alchemy view = prompt.alchemy;
        if (target == RoomAlchemy.PICK && view.inputs.size() >= 3) return;
        respond(prompt, target);
    }

    void alchemyPopulate(List<Item> ingredients) {
        Wire.Prompt prompt = displayed;
        if (prompt == null || prompt.kind != Wire.PromptKind.ALCHEMY) return;
        // The guide proposes item IDs, not a recipe. The server resolves and validates all reservations.
        List<Integer> eligible = prompt.alchemy.eligible;
        List<Integer> selection = new ArrayList<>(3);
        for (Item wanted : ingredients) {
            int needed = wanted.quantity();
            for (Item item : RegisteredRecipe.similarItems(Dungeon.hero.belongings, wanted)) {
                int index = eligible.indexOf(mirror.itemId(item)) + 1;
                if (index == 0 || (item.getClass() == wanted.getClass() && !item.isIdentified())) continue;
                boolean whole = RegisteredRecipe.wholeStack(item);
                int reserved = 0;
                for (int existing : selection) if (existing == index) reserved++;
                int units = whole ? reserved == 0 ? 1 : 0 : Math.min(needed, item.quantity() - reserved);
                if (selection.size() + units > 3) return;
                for (int i = 0; i < units; i++) selection.add(index);
                needed -= whole && units > 0 ? item.quantity() : units;
                if (needed <= 0) break;
            }
            if (needed > 0) return;
        }
        int target = RoomAlchemy.populateTarget(selection);
        if (target != 0) respond(prompt, target);
    }

    private static Item displayItem(Wire.AlchemyItem view) {
        return new DisplayItem(view.image, view.quantity, view.title, view.info);
    }

    /** A native widget adapter, not a mirrored inventory item and never a decoded class. */
    private static final class DisplayItem extends Item {
        private final String displayTitle, displayInfo;

        DisplayItem(int sprite, int count, String title, String info) {
            image = sprite;
            quantity(count);
            displayTitle = title;
            displayInfo = info;
        }

        @Override public String name() { return displayTitle; }
        @Override public String title() { return displayTitle; }
        @Override public String info() { return displayInfo; }
        @Override public boolean isIdentified() { return true; }
    }

    private void showReward(Wire.Prompt prompt) {
        final int width = 120, buttonSize = 32, gap = 5;
        Window chooser = new Window() {
            @Override public void onBackPressed() {
                if (window == this && rewardDetail == null && respond(prompt, 0)) hide();
            }
        };
        IconTitle title = new IconTitle();
        title.label(prompt.title);
        title.setRect(0, 0, width, 0);
        chooser.add(title);
        RenderedTextBlock message = PixelScene.renderTextBlock(prompt.body, 6);
        message.maxWidth(width);
        message.setPos(0, title.bottom() + 2);
        chooser.add(message);

        float x = (width - 2 * buttonSize - gap) / 2f, y = message.bottom() + gap;
        for (int i = 0; i < prompt.rewards.size(); i++) {
            final int rewardChoice = i + 1;
            Wire.RewardItem reward = prompt.rewards.get(i);
            ItemButton button = new ItemButton() {
                @Override protected void onClick() {
                    if (window != chooser || rewardDetail != null || !canRespond(prompt)) return;
                    // Previewing, cancelling or backing out of this detail is entirely local.
                    rewardDetail = new RewardDetail(item(), prompt, rewardChoice, chooser);
                    GameScene.show(rewardDetail);
                }
            };
            button.item(new DisplayItem(reward.image, 1, reward.title, reward.info));
            button.setRect(x, y, buttonSize, buttonSize);
            chooser.add(button);
            x += buttonSize + gap;
        }
        chooser.resize(width, (int) y + buttonSize + gap);
        window = chooser;
        GameScene.show(chooser);
    }

    private final class RewardDetail extends WndInfoItem {
        RewardDetail(Item item, Wire.Prompt prompt, int slot, Window chooser) {
            super(item);
            RedButton confirm = new RedButton(Messages.get(WndSadGhost.class, "confirm")) {
                @Override protected void onClick() {
                    if (rewardDetail != RewardDetail.this || !respond(prompt, slot)) return;
                    RewardDetail.this.hide();
                    chooser.hide();
                }
            };
            RedButton cancel = new RedButton(Messages.get(WndSadGhost.class, "cancel")) {
                @Override protected void onClick() { RewardDetail.this.hide(); }
            };
            confirm.setRect(0, height + 2, width / 2f - 1, 16);
            cancel.setRect(confirm.right() + 2, confirm.top(), confirm.width(), 16);
            add(confirm);
            add(cancel);
            resize(width, (int) cancel.bottom());
        }

        @Override public void hide() {
            if (rewardDetail == this) rewardDetail = null;
            super.hide();
        }
    }

    private void showEnchantment(Wire.Prompt prompt) {
        window = new WndOptions(new ItemSprite(new ScrollOfEnchantment()), prompt.title, prompt.body,
                prompt.options.toArray(new String[0])) {
            @Override protected void onSelect(int index) { respond(prompt, index + 1); }
            @Override public void onBackPressed() { /* Use the explicit Cancel button, as in vanilla. */ }
            @Override protected boolean hasInfo(int index) { return index < prompt.enchantmentInfo.size(); }
            @Override protected void onInfo(int index) {
                if (!canRespond(prompt)) return;
                enchantmentDetail = new WndTitledMessage(Icons.get(Icons.INFO), Messages.titleCase(prompt.options.get(index)),
                        prompt.enchantmentInfo.get(index)) {
                    @Override public void hide() {
                        enchantmentDetail = null;
                        super.hide();
                    }
                };
                GameScene.show(enchantmentDetail);
            }
        };
        GameScene.show(window);
    }

    private boolean showUpgrade(Wire.Prompt prompt) {
        Wire.Upgrade upgrade = prompt.upgrade;
        Item target = mirroredItem(upgrade.targetId);
        boolean detached = upgrade.sourceId == 0;
        Item source = detached ? NativeUpgradePrompt.detachedScrollPreview(upgrade.detachedSprite)
                : mirroredItem(upgrade.sourceId);
        if (target == null || source == null) return false;
        WndUpgrade window = new WndUpgrade(source, target, detached);
        ((NativeUpgradePrompt) window).roomUpgradeAnswer(choice -> respond(prompt, choice));
        this.window = window;
        GameScene.show(window);
        return true;
    }

    private void showTrade(Wire.Prompt prompt) {
        WndTradeItem trade;
        if (prompt.kind == Wire.PromptKind.BUY) {
            Heap stock = Dungeon.level.heaps.get(prompt.sourceId - 1);
            if (stock == null || stock.type != Heap.Type.FOR_SALE || stock.size() != 1) {
                respond(prompt, 0);
                return;
            }
            trade = new WndTradeItem(stock);
        } else {
            Item item = mirroredSource(prompt);
            if (item == null) {
                respond(prompt, 0);
                return;
            }
            trade = new WndTradeItem(item, null);
        }
        ((NativeTradePrompt) trade).roomTradeAnswer(target -> respond(prompt, target));
        window = trade;
        GameScene.show(trade);
    }

    private boolean showProgression(Wire.Prompt prompt) {
        Hero hero = Dungeon.hero;
        Item source = mirroredSource(prompt);
        Window chooser;
        if (prompt.kind == Wire.PromptKind.SUBCLASS && source instanceof TengusMask) {
            chooser = new WndChooseSubclass((TengusMask) source, hero);
        } else if (prompt.kind == Wire.PromptKind.ABILITY) {
            Armor armor = hero.belongings.armor();
            if (source instanceof KingsCrown && armor != null) {
                chooser = new WndChooseAbility((KingsCrown) source, armor, hero);
            } else if (source instanceof ClassArmor && source == armor) {
                chooser = new WndChooseAbility(null, armor, hero);
            } else {
                return false;
            }
        } else {
            return false;
        }
        progression = new NativeClassPrompt(chooser, (target, random) -> {
            if (respond(prompt, target)) randomResult = random ? prompt : null;
        });
        GameScene.show(chooser);
        return true;
    }

    private boolean showGiftQuantity(Wire.Prompt prompt) {
        Item item = mirroredSource(prompt);
        if (item == null || item.quantity() <= 1) return false;
        window = new GiftQuantityWindow(prompt, item);
        GameScene.show(window);
        return true;
    }

    private final class GiftQuantityWindow extends Window {
        private final Wire.Prompt prompt;
        private final int max;
        private int amount = 1;
        private final RenderedTextBlock countLabel;
        private final StyledButton minusBtn, plusBtn, minus5Btn, plus5Btn;

        GiftQuantityWindow(Wire.Prompt prompt, Item item) {
            this.prompt = prompt;
            this.max = item.quantity();
            final int w = 128;

            IconTitle title = new IconTitle(new ItemSprite(item), HudText.text("gift_qty_title"));
            title.setRect(0, 0, w, 0);
            add(title);

            RenderedTextBlock subtitle = PixelScene.renderTextBlock(
                    HudText.text("gift_qty_body", Messages.titleCase(item.name()), max), 6);
            subtitle.maxWidth(w);
            subtitle.setPos(0, title.bottom() + 2);
            add(subtitle);

            float y = subtitle.bottom() + 6;
            boolean step5 = max >= 10;
            int stepW = step5 ? 20 : 24;
            int btnH = 18;
            int gap = 2;

            if (step5) {
                minus5Btn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, "-5", 7) {
                    @Override protected void onClick() { setAmount(amount - 5); }
                };
                minus5Btn.setRect(0, y, stepW, btnH);
                add(minus5Btn);
            } else {
                minus5Btn = null;
            }

            float minusX = step5 ? stepW + gap : 0;
            minusBtn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, "-", 8) {
                @Override protected void onClick() { setAmount(amount - 1); }
            };
            minusBtn.setRect(minusX, y, stepW, btnH);
            add(minusBtn);

            if (step5) {
                plus5Btn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, "+5", 7) {
                    @Override protected void onClick() { setAmount(amount + 5); }
                };
                plus5Btn.setRect(w - stepW, y, stepW, btnH);
                add(plus5Btn);
            } else {
                plus5Btn = null;
            }

            float plusX = step5 ? w - 2 * stepW - gap : w - stepW;
            plusBtn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, "+", 8) {
                @Override protected void onClick() { setAmount(amount + 1); }
            };
            plusBtn.setRect(plusX, y, stepW, btnH);
            add(plusBtn);

            countLabel = PixelScene.renderTextBlock(9);
            countLabel.hardlight(TITLE_COLOR);
            add(countLabel);

            y += btnH + 4;

            // Quick presets: 1 / Half (if max >= 3) / All
            if (max >= 3) {
                int pW = (w - 2 * gap) / 3;
                int half = Math.max(1, max / 2);
                StyledButton oneBtn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, "1", 6) {
                    @Override protected void onClick() { setAmount(1); }
                };
                oneBtn.setRect(0, y, pW, 15);
                add(oneBtn);

                StyledButton halfBtn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, HudText.text("gift_qty_half", half), 6) {
                    @Override protected void onClick() { setAmount(half); }
                };
                halfBtn.setRect(pW + gap, y, pW, 15);
                add(halfBtn);

                StyledButton allBtn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, HudText.text("gift_qty_all", max), 6) {
                    @Override protected void onClick() { setAmount(max); }
                };
                allBtn.setRect(2 * (pW + gap), y, w - 2 * (pW + gap), 15);
                add(allBtn);
                y += 15 + 5;
            } else {
                int pW = (w - gap) / 2;
                StyledButton oneBtn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, "1", 6) {
                    @Override protected void onClick() { setAmount(1); }
                };
                oneBtn.setRect(0, y, pW, 15);
                add(oneBtn);

                StyledButton allBtn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, HudText.text("gift_qty_all", max), 6) {
                    @Override protected void onClick() { setAmount(max); }
                };
                allBtn.setRect(pW + gap, y, w - pW - gap, 15);
                add(allBtn);
                y += 15 + 5;
            }

            int actionW = (w - gap) / 2;
            RedButton confirm = new RedButton(HudText.text("gift_qty_confirm")) {
                @Override protected void onClick() {
                    if (respond(prompt, amount)) hide();
                }
            };
            confirm.setRect(0, y, actionW, 18);
            add(confirm);

            RedButton cancel = new RedButton(HudText.text("cancel")) {
                @Override protected void onClick() {
                    if (respond(prompt, 0)) hide();
                }
            };
            cancel.setRect(actionW + gap, y, w - actionW - gap, 18);
            add(cancel);

            resize(w, (int) cancel.bottom());
            refreshAmount(w, minusBtn.top(), btnH);
        }

        private void setAmount(int next) {
            int clamped = Math.max(1, Math.min(max, next));
            if (clamped == amount) return;
            amount = clamped;
            refreshAmount(width, minusBtn.top(), (int) minusBtn.height());
        }

        private void refreshAmount(int w, float rowTop, int rowH) {
            countLabel.text(amount + " / " + max);
            countLabel.setPos((w - countLabel.width()) / 2f, rowTop + (rowH - countLabel.height()) / 2f);
            PixelScene.align(countLabel);
            minusBtn.enable(amount > 1);
            plusBtn.enable(amount < max);
            if (minus5Btn != null) minus5Btn.enable(amount > 1);
            if (plus5Btn != null) plus5Btn.enable(amount < max);
        }

        @Override public void onBackPressed() {
            if (window == this && respond(prompt, 0)) hide();
        }
    }

    private Item mirroredSource(Wire.Prompt prompt) {
        return mirroredItem(prompt.sourceId);
    }

    private Item mirroredItem(int id) {
        for (Item item : Dungeon.hero.belongings) {
            if (mirror.itemId(item) == id) return item;
        }
        return null;
    }

    private void showRandomResult() {
        if (randomResult == null || client.prompt() == randomResult) return;
        Wire.Prompt resolved = randomResult;
        randomResult = null;
        Hero hero = Dungeon.hero;
        // The mirror arrives before the prompt clear. An expired/rejected choice leaves the source intact.
        if (!client.joined() || client.prompt() != null || !hero.isAlive() || mirroredSource(resolved) != null) return;
        if (resolved.kind == Wire.PromptKind.SUBCLASS && hero.subClass != HeroSubClass.NONE) {
            GameScene.show(new WndInfoSubclass(hero.heroClass, hero.subClass));
        } else if (resolved.kind == Wire.PromptKind.ABILITY && hero.armorAbility != null) {
            GameScene.show(new WndInfoArmorAbility(hero.heroClass, hero.armorAbility));
        }
    }

    private boolean canPresent(Wire.Prompt prompt) {
        if (Game.switchingScene()) return false;
        if (prompt.kind != Wire.PromptKind.OPTIONS) return mirrorCurrent;
        // Text-only choices need the right floor, not the latest movement or item mirror.
        Wire.Snapshot view = client.snapshot();
        return view != null && view.depth == Dungeon.depth && view.branch == Dungeon.branch;
    }

    private boolean canRespond(Wire.Prompt prompt) {
        return displayed == prompt && client.prompt() == prompt && !answered && client.deciding()
                && canPresent(prompt);
    }

    private boolean respond(Wire.Prompt prompt, int target) {
        if (!canRespond(prompt)) return false;
        answered = true;
        if (prompt.kind == Wire.PromptKind.CELL) clearSlotRequest();
        client.respond(prompt, target);
        return true;
    }

    void clear() {
        randomResult = null;
        clearSlotRequest();
        closeDisplayed();
    }

    private void closeDisplayed() {
        displayed = null;
        answered = false;
        CellSelector.Listener old = cellSelector;
        cellSelector = null;
        if (old != null) {
            QuickSlotButton.cancel();
            if (NativePlay.hasCellSelector(old)) GameScene.cancelCellSelector();
        }
        Window activeBag = WndBag.INSTANCE;
        if (itemSelector != null && activeBag instanceof RoomPrompts.BagAccess
                && ((RoomPrompts.BagAccess) activeBag).roomSelector() == itemSelector) {
            window = activeBag;
        }
        itemSelector = null;
        if (progression != null) progression.close();
        progression = null;
        if (rewardDetail != null) rewardDetail.hide();
        if (enchantmentDetail != null) enchantmentDetail.hide();
        if (window != null && window.parent != null) window.hide();
        window = null;
    }

    /** A vanilla split-guide toggle recreates the scene, not the server workbench. */
    void recreateAlchemy() {
        Wire.Alchemy workbench = lastWorkbench;
        reset();
        lastWorkbench = workbench;
    }

    /** A recreated GameScene has already discarded the old selector and window. */
    void reset() {
        displayed = null;
        cellSelector = null;
        slotRequest = null;
        mirrorCurrent = false;
        window = null;
        rewardDetail = null;
        enchantmentDetail = null;
        progression = null;
        randomResult = null;
        itemSelector = null;
        answered = false;
        renderedAlchemy = false;
        renderedWorkbench = lastWorkbench = null;
    }
}
