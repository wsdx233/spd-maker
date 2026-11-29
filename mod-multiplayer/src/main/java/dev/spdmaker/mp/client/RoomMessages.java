package dev.spdmaker.mp.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Client-side localization for canonical English server notices, errors and custom room prompts. */
final class RoomMessages {
    private static final Map<String, String> EXACT = new HashMap<>();

    static {
        // Fixed room notices
        EXACT.put("Goo has been defeated!", "notice_goo_defeated");
        EXACT.put("The party has fallen.", "notice_party_fallen");
        EXACT.put("The host saved the expedition.", "notice_host_saved");

        // RoomServer / DungeonWorld / Bridge validation and presentation errors
        EXACT.put("Only the room leader can start", "err_leader_start");
        EXACT.put("Only the room leader can choose after defeat", "err_leader_defeat");
        EXACT.put("You cannot act", "err_cannot_act");
        EXACT.put("You cannot assign a quickslot now", "err_cannot_quickslot");
        EXACT.put("Invalid quickslot", "err_invalid_quickslot");
        EXACT.put("That floor has changed", "err_floor_changed");
        EXACT.put("That item cannot be assigned to a quickslot", "err_item_no_quickslot");
        EXACT.put("You cannot upgrade talents", "err_cannot_talent");
        EXACT.put("That talent cannot be upgraded", "err_talent_cannot_upgrade");
        EXACT.put("That talent is not available", "err_talent_unavailable");
        EXACT.put("Invalid action", "err_invalid_action");
        EXACT.put("That prompt has expired", "err_prompt_expired");
        EXACT.put("You are paralysed", "err_paralysed");
        EXACT.put("Answer or cancel the current prompt", "err_answer_prompt");
        EXACT.put("You are rooted", "err_rooted");
        EXACT.put("Invalid wait", "err_invalid_wait");
        EXACT.put("Invalid search", "err_invalid_search");
        EXACT.put("That tile is not visible or explored", "err_tile_unseen");
        EXACT.put("That item no longer offers this action", "err_item_action_unavailable");
        EXACT.put("That teammate cannot receive a gift here", "err_gift_cannot_here");
        EXACT.put("That tombstone is no longer visible", "err_tomb_unseen");
        EXACT.put("Move next to the tombstone to revive your teammate", "err_tomb_move_next");
        EXACT.put("That action is no longer available", "err_action_unavailable");
        EXACT.put("Invalid rest mode", "err_invalid_rest");
        EXACT.put("Move one tile at a time", "err_move_one_tile");
        EXACT.put("Tile occupied", "err_tile_occupied");
        EXACT.put("Need an iron key", "err_need_iron_key");
        EXACT.put("Need a crystal key", "err_need_crystal_key");
        EXACT.put("Need a worn key", "err_need_worn_key");
        EXACT.put("Tile blocked", "err_tile_blocked");
        EXACT.put("No visible enemy", "err_no_visible_enemy");
        EXACT.put("Enemy out of reach", "err_enemy_out_of_reach");
        EXACT.put("You are charmed", "err_charmed");
        EXACT.put("Invalid stair request", "err_invalid_stairs");
        EXACT.put("Gather at the requested stairs", "err_gather_stairs");
        EXACT.put("Stand on the requested stairs", "err_stand_stairs");
        EXACT.put("Unsupported action", "err_unsupported_action");
        EXACT.put("That target is not visible or explored", "err_target_unseen");
        EXACT.put("That item can no longer be selected", "err_item_unselectable");
        EXACT.put("Invalid option", "err_invalid_option");
        EXACT.put("That workbench choice is not available", "err_workbench_unavailable");
        EXACT.put("Invalid upgrade choice", "err_invalid_upgrade");
        EXACT.put("That augmentation is not available", "err_augment_unavailable");
        EXACT.put("Invalid outfit slot", "err_invalid_outfit");
        EXACT.put("Invalid reward choice", "err_invalid_reward");
        EXACT.put("Divination results can only be dismissed", "err_divination_dismiss");
        EXACT.put("Invalid progression choice", "err_invalid_progression");
        EXACT.put("That trade choice is not available", "err_trade_unavailable");
        EXACT.put("Invalid prompt", "err_invalid_prompt");
        EXACT.put("That teammate can no longer receive the gift", "err_gift_teammate_gone");
        EXACT.put("That teammate's backpack has no room for this gift", "err_gift_teammate_no_room");
        EXACT.put("This item could not be transferred", "err_gift_transfer_failed");
        EXACT.put("Invalid gift quantity", "err_gift_invalid_qty");
        EXACT.put("There is no path to the tombstone", "err_tomb_no_path");
        EXACT.put("There is no free tile near that tombstone", "err_tomb_no_space");
        EXACT.put("There is no path to that teammate", "err_follow_no_path");
        EXACT.put("This prompt has too many options", "err_prompt_too_many");
        EXACT.put("You can only swap with an available teammate on an adjacent walkable tile", "err_swap_unavailable");
        EXACT.put("The party must agree and gather at these stairs", "err_party_gather_stairs");
        EXACT.put("The stairs are locked", "err_stairs_locked");
        EXACT.put("Only the ascending Amulet bearer can leave for the surface", "err_amulet_surface_only");
        EXACT.put("The stairs have no destination", "err_stairs_no_dest");
        EXACT.put("Use the escape crystal to leave the vault", "err_vault_escape_crystal");
        EXACT.put("The blacksmith has not opened the mine", "err_mine_closed");
        EXACT.put("Bring the quest pickaxe", "err_need_pickaxe");
        EXACT.put("The Amulet's curse keeps you on the main route", "err_amulet_main_route");
        EXACT.put("The Imp's vault is not available to this hero", "err_vault_unavailable");
        EXACT.put("A teammate cannot enter the vault", "err_vault_teammate_blocked");
        EXACT.put("Another explorer is already in the vault", "err_vault_occupied");
        EXACT.put("Gather at the vault entrance", "err_vault_gather");
        EXACT.put("The escape crystal is no longer available", "err_crystal_unavailable");
        EXACT.put("The party is already leaving the vault", "err_vault_leaving");
        EXACT.put("The vault has no exit", "err_vault_no_exit");
        EXACT.put("Gather at the stairs with the Amulet", "err_gather_amulet_stairs");
        EXACT.put("Travel was cancelled", "err_travel_cancelled");
        EXACT.put("Unknown transit destination", "err_transit_unknown");
        EXACT.put("The Passage destination is sealed", "err_passage_sealed");
        EXACT.put("The transit destination is sealed", "err_transit_sealed");
        EXACT.put("The transit destination cell is not available", "err_transit_cell_unavailable");
        EXACT.put("There is no free space for the party to land", "err_no_landing_space");
        EXACT.put("A traveler is missing their vault stash", "err_missing_vault_stash");
        EXACT.put("The destination has no matching stairs", "err_dest_no_stairs");
        EXACT.put("The destination stairs are sealed", "err_dest_stairs_sealed");
        EXACT.put("There is no free space by the destination stairs", "err_dest_stairs_no_space");
        EXACT.put("The quest character is no longer in reach", "err_quest_out_of_reach");
        EXACT.put("That quest offer is no longer available", "err_quest_offer_unavailable");
        EXACT.put("That item choice is no longer available", "err_item_choice_unavailable");
        EXACT.put("Divination results require an active room action", "err_divination_active");
        EXACT.put("That progression choice is no longer available", "err_progression_unavailable");
        EXACT.put("That item can no longer be upgraded", "err_item_cannot_upgrade");
        EXACT.put("That price or your gold balance has changed", "err_price_changed");
        EXACT.put("Not enough gold at the adjusted price", "err_not_enough_gold");
        EXACT.put("That sale offer has changed", "err_sale_changed");
        EXACT.put("That buyback offer has changed", "err_buyback_changed");
        EXACT.put("That steal offer has changed", "err_steal_changed");
        EXACT.put("That item is no longer for sale", "err_item_not_for_sale");
        EXACT.put("The shopkeeper is no longer in reach", "err_shop_out_of_reach");
        EXACT.put("That item can no longer be sold", "err_item_cannot_sell");
        EXACT.put("That vault reward is no longer available", "err_vault_reward_unavailable");
        EXACT.put("The Rat King's offer needs a room prompt", "err_ratking_prompt");
        EXACT.put("The Rat King's offer is no longer available", "err_ratking_unavailable");
        EXACT.put("That toolkit upgrade is no longer available", "err_toolkit_unavailable");
        EXACT.put("This alchemy workbench is no longer within reach", "err_alchemy_out_of_reach");
        EXACT.put("That ingredient is no longer available", "err_ingredient_unavailable");
        EXACT.put("Those ingredients are no longer available", "err_ingredients_unavailable");
        EXACT.put("That recipe or its ingredients have changed", "err_recipe_changed");
        EXACT.put("Not enough alchemy energy", "err_not_enough_energy");
        EXACT.put("That ingredient could not be split", "err_ingredient_split");
        EXACT.put("That catalyst is no longer available", "err_catalyst_unavailable");
        EXACT.put("That item can no longer be energized", "err_item_cannot_energize");
        EXACT.put("That energy offer has changed", "err_energy_offer_changed");
        EXACT.put("That item could not be split", "err_item_split");
        EXACT.put("This mastery potion choice is no longer available", "err_mastery_unavailable");
        EXACT.put("This action needs a scene that is not available in rooms yet", "err_scene_unavailable");
        EXACT.put("Target selection requires a player decision", "err_target_decision");
        EXACT.put("Item selection requires a player decision", "err_item_decision");
        EXACT.put("This action needs a window that is not available in rooms yet", "err_window_unavailable");
        EXACT.put("Alchemy is not available from a room action yet", "err_alchemy_action_unavailable");
        EXACT.put("This action needs floor travel that is not available in rooms yet", "err_travel_unavailable");
        EXACT.put("Reading the spellbook requires an active room action", "err_spellbook_active");
        EXACT.put("The spellbook can no longer be read", "err_spellbook_unavailable");
        EXACT.put("The empowered scroll is no longer available", "err_empowered_scroll_unavailable");
        EXACT.put("That jump is no longer available", "err_jump_unavailable");
        EXACT.put("That hero is no longer available", "err_seat_unavailable");
        EXACT.put("The expedition has ended; join the lobby again", "err_expedition_ended");
        EXACT.put("No active expedition to save", "err_no_active_save");
        EXACT.put("Required Lua mods do not match this save", "err_save_mod_mismatch");
    }

    private RoomMessages() { }

    static String sender(int playerId, String name) {
        return playerId == 0 ? HudText.text("notice_sender") : name;
    }

    static String messageText(int playerId, String text) {
        return playerId == 0 ? notice(text) : text;
    }

    static String notice(String text) {
        if (text == null || text.isEmpty()) return "";
        String key = EXACT.get(text);
        if (key != null) return HudText.text(key);

        if (text.startsWith("Following ") && text.endsWith(".")) {
            String target = text.substring("Following ".length(), text.length() - 1);
            return HudText.text("notice_following", target);
        }
        if (text.endsWith(" locked Wait Me for five decisions.")) {
            return HudText.text("notice_wait_lock", text.substring(0, text.length() - " locked Wait Me for five decisions.".length()));
        }
        if (text.endsWith(" asked the party to wait.")) {
            return HudText.text("notice_wait_ask", text.substring(0, text.length() - " asked the party to wait.".length()));
        }
        if (text.endsWith(" left the hero vacant.")) {
            return HudText.text("notice_seat_vacant", text.substring(0, text.length() - " left the hero vacant.".length()));
        }
        if (text.endsWith(" rejoined the expedition.")) {
            return HudText.text("notice_seat_rejoined", text.substring(0, text.length() - " rejoined the expedition.".length()));
        }
        int tookOverIdx = text.indexOf(" took over ");
        if (tookOverIdx > 0 && text.endsWith("'s hero.")) {
            String replacement = text.substring(0, tookOverIdx);
            String previous = text.substring(tookOverIdx + " took over ".length(), text.length() - "'s hero.".length());
            return HudText.text("notice_seat_takeover", replacement, previous);
        }
        int revivedIdx = text.indexOf(" was revived by ");
        if (revivedIdx > 0 && text.endsWith(".")) {
            String owner = text.substring(0, revivedIdx);
            String rescuer = text.substring(revivedIdx + " was revived by ".length(), text.length() - 1);
            return HudText.text("notice_revived", owner, rescuer);
        }
        int gaveIdx = text.indexOf(" gave ");
        if (gaveIdx > 0 && text.endsWith(".")) {
            int crossIdx = text.indexOf(" × ", gaveIdx + " gave ".length());
            int toIdx = crossIdx > 0 ? text.lastIndexOf(" to ") : -1;
            if (crossIdx > 0 && toIdx > crossIdx + " × ".length()) {
                String sender = text.substring(0, gaveIdx);
                String qty = text.substring(gaveIdx + " gave ".length(), crossIdx);
                String item = text.substring(crossIdx + " × ".length(), toIdx);
                String recipient = text.substring(toIdx + " to ".length(), text.length() - 1);
                return HudText.text("notice_gift_given", sender, qty, item, recipient);
            }
        }
        if (text.endsWith(" began the Amulet's Ascension challenge.")) {
            return HudText.text("notice_ascent_start", text.substring(0, text.length() - " began the Amulet's Ascension challenge.".length()));
        }
        if (text.endsWith(" brought the Amulet to the surface!")) {
            return HudText.text("notice_amulet_surface", text.substring(0, text.length() - " brought the Amulet to the surface!".length()));
        }
        if (text.endsWith(" claimed victory with the Amulet!")) {
            return HudText.text("notice_amulet_victory", text.substring(0, text.length() - " claimed victory with the Amulet!".length()));
        }
        if (text.startsWith("The party used Passage to reach floor ") && text.endsWith(".")) {
            String depth = text.substring("The party used Passage to reach floor ".length(), text.length() - 1);
            return HudText.text("notice_passage_floor", depth);
        }
        if (text.startsWith("Arrived on floor ") && text.endsWith(".")) {
            String depth = text.substring("Arrived on floor ".length(), text.length() - 1);
            return HudText.text("notice_arrived_floor", depth);
        }
        if (text.startsWith("The party fell to floor ") && text.endsWith(".")) {
            String depth = text.substring("The party fell to floor ".length(), text.length() - 1);
            return HudText.text("notice_fell_floor", depth);
        }
        String floorMove = localizeFloorMove(text, "The party descended to floor ", "notice_descend_floor", "notice_descend_branch");
        if (floorMove != null) return floorMove;
        floorMove = localizeFloorMove(text, "The party ascended to floor ", "notice_ascend_floor", "notice_ascend_branch");
        if (floorMove != null) return floorMove;
        return text;
    }

    private static String localizeFloorMove(String text, String prefix, String mainKey, String branchKey) {
        if (!text.startsWith(prefix) || !text.endsWith(".")) return null;
        String tail = text.substring(prefix.length(), text.length() - 1);
        int branchIdx = tail.indexOf(" (branch ");
        if (branchIdx > 0 && tail.endsWith(")")) {
            String depth = tail.substring(0, branchIdx);
            String branch = tail.substring(branchIdx + " (branch ".length(), tail.length() - 1);
            return HudText.text(branchKey, depth, branch);
        }
        return HudText.text(mainKey, tail);
    }

    static String promptTitle(String title) {
        if (title == null || title.isEmpty()) return "";
        if (title.startsWith("Choose an item to give to ")) {
            return HudText.text("prompt_gift_pick", title.substring("Choose an item to give to ".length()));
        }
        if (title.startsWith("Revive ") && title.endsWith("?")) {
            return HudText.text("prompt_revive_title", title.substring("Revive ".length(), title.length() - 1));
        }
        return title;
    }

    static String promptBody(String body) {
        if (body == null || body.isEmpty()) return "";
        if (body.startsWith("Reviving this teammate takes ") && body.endsWith(" turns.")) {
            String turns = body.substring("Reviving this teammate takes ".length(), body.length() - " turns.".length());
            return HudText.text("prompt_revive_body", turns);
        }
        return body;
    }

    static String[] promptOptions(List<String> options) {
        String[] result = new String[options.size()];
        for (int i = 0; i < options.size(); i++) {
            String option = options.get(i);
            switch (option) {
                case "Revive": result[i] = HudText.text("prompt_opt_revive"); break;
                case "Cancel": result[i] = HudText.text("cancel"); break;
                case "Accept": result[i] = HudText.text("prompt_opt_accept"); break;
                case "Decline": result[i] = HudText.text("prompt_opt_decline"); break;
                case "OK": result[i] = HudText.text("prompt_opt_ok"); break;
                default: result[i] = option; break;
            }
        }
        return result;
    }
}
