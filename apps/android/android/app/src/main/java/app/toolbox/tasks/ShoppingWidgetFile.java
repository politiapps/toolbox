package app.toolbox.tasks;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.documentfile.provider.DocumentFile;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The one place the widget touches shopping-list.json directly. Unlike the
 * tasks widget's raw-string patch, this file is already structured JSON, so
 * checking an item off is a straightforward find-by-id and field flip — no
 * parser duplication needed, since @toolbox/task-core's `checked` semantics
 * are just a boolean, not something the app derives at render time.
 */
final class ShoppingWidgetFile {

    private static final String CAP_STORE = "CapacitorStorage";
    /** Vault-relative path, fixed — see SHOPPING_PATH in @toolbox/task-core. */
    private static final String SHOPPING_PATH = "shopping-list.json";

    private ShoppingWidgetFile() {}

    static void checkItem(Context ctx, String id) {
        String treeUri = vaultTreeUri(ctx);
        if (treeUri == null) return;
        try {
            DocumentFile doc = TreeFiles.resolve(ctx, treeUri, SHOPPING_PATH, false);
            if (doc == null || !doc.exists()) return;
            String content = TreeFiles.read(ctx, doc.getUri());
            JSONObject root = new JSONObject(content);
            JSONArray items = root.optJSONArray("items");
            if (items == null) return;
            boolean found = false;
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                if (id.equals(item.optString("id"))) {
                    item.put("checked", true);
                    found = true;
                    break;
                }
            }
            if (!found) return; // item changed externally — the app will resync
            TreeFiles.write(ctx, doc.getUri(), root.toString(2) + "\n");
            removeFromCache(ctx, id);
        } catch (Exception ignored) {
            // Leave the widget as-is; opening the app will reconcile.
        }
    }

    /** The vault's tree grant URI from the app's settings, or null if no vault linked. */
    private static String vaultTreeUri(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(CAP_STORE, Context.MODE_PRIVATE);
        String settings = sp.getString("settings", null);
        if (settings == null) return null;
        try {
            JSONObject o = new JSONObject(settings);
            JSONObject vault = o.optJSONObject("vault");
            if (vault == null) return null;
            String treeUri = vault.optString("uri", "");
            return treeUri.isEmpty() ? null : treeUri;
        } catch (Exception e) {
            return null;
        }
    }

    /** Drop the just-checked item from the cache so the widget updates instantly. */
    private static void removeFromCache(Context ctx, String id) {
        String cache = WidgetPrefs.readShoppingCache(ctx);
        if (cache == null) return;
        try {
            JSONObject root = new JSONObject(cache);
            JSONArray items = root.optJSONArray("items");
            if (items == null) return;
            JSONArray kept = new JSONArray();
            for (int j = 0; j < items.length(); j++) {
                JSONObject i = items.getJSONObject(j);
                if (!id.equals(i.optString("id"))) kept.put(i);
            }
            root.put("items", kept);
            WidgetPrefs.writeShoppingCache(ctx, root.toString());
        } catch (Exception ignored) {
        }
    }
}
