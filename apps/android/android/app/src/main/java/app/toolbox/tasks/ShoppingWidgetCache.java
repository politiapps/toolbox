package app.toolbox.tasks;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Reads the flat JSON snapshot the app writes (active, unchecked shopping
 * items) and turns it into rows grouped Store → Category, alphabetically —
 * the same shape a person would actually walk a store in. No JSON model is
 * shared with @toolbox/task-core here; the snapshot is already flat.
 */
final class ShoppingWidgetCache {

    private ShoppingWidgetCache() {}

    /** One rendered line: a header (store or category), or an item. */
    static final class Item {
        final boolean header;
        /** For headers: the display text. For items: the item name. */
        final String text;
        /** Item id, used to locate it in shopping-list.json when checked off. */
        final String id;
        final String quantity;
        /** For headers only: what the header is coloured by (store or category name). */
        final String groupKey;
        /** For headers only: true for a top-level store header, false for a category sub-header. */
        final boolean storeLevel;

        private Item(boolean header, String text, String id, String quantity, String groupKey, boolean storeLevel) {
            this.header = header;
            this.text = text;
            this.id = id;
            this.quantity = quantity;
            this.groupKey = groupKey;
            this.storeLevel = storeLevel;
        }

        static Item storeHeader(String name) {
            return new Item(true, name, null, null, name, true);
        }

        static Item categoryHeader(String name) {
            return new Item(true, name, null, null, name, false);
        }

        static Item row(ShoppingRow r) {
            return new Item(false, r.name, r.id, r.quantity, null, false);
        }
    }

    private static final class ShoppingRow {
        String id, name, quantity, store, category;
    }

    private static List<ShoppingRow> parse(Context ctx) {
        List<ShoppingRow> out = new ArrayList<>();
        String raw = WidgetPrefs.readShoppingCache(ctx);
        if (raw == null) return out;
        try {
            JSONArray items = new JSONObject(raw).optJSONArray("items");
            if (items == null) return out;
            for (int i = 0; i < items.length(); i++) {
                JSONObject o = items.getJSONObject(i);
                ShoppingRow r = new ShoppingRow();
                r.id = o.optString("id");
                r.name = o.optString("name");
                r.quantity = o.optString("quantity");
                r.store = o.optString("store");
                r.category = o.optString("category");
                out.add(r);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** Build the rows for the widget: grouped Store → Category → items, all alphabetical. */
    static List<Item> items(Context ctx) {
        List<Item> out = new ArrayList<>();
        List<ShoppingRow> all = parse(ctx);
        Collections.sort(all, Comparator
            .<ShoppingRow, String>comparing(r -> r.store)
            .thenComparing(r -> r.category)
            .thenComparing(r -> r.name));

        String store = null;
        String category = null;
        for (ShoppingRow r : all) {
            if (!r.store.equals(store)) {
                store = r.store;
                category = null;
                out.add(Item.storeHeader(store));
            }
            if (!r.category.equals(category)) {
                category = r.category;
                out.add(Item.categoryHeader(category));
            }
            out.add(Item.row(r));
        }
        return out;
    }
}
