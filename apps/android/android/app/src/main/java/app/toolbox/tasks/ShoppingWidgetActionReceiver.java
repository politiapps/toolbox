package app.toolbox.tasks;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

/**
 * Handles taps inside the shopping widget list. The checkbox checks an item
 * off in place (no app launch); tapping the text opens the app.
 */
public class ShoppingWidgetActionReceiver extends BroadcastReceiver {

    static final String ACTION_ROW = "app.toolbox.tasks.SHOPPING_WIDGET_ROW";
    static final String EXTRA_ACTION = "action";
    static final String EXTRA_ID = "id";
    static final String ACTION_CHECK = "check";
    static final String ACTION_OPEN = "open";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String action = intent.getStringExtra(EXTRA_ACTION);
        if (ACTION_OPEN.equals(action)) {
            Intent open = new Intent(ctx, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(open);
            return;
        }
        if (ACTION_CHECK.equals(action)) {
            String id = intent.getStringExtra(EXTRA_ID);
            if (id != null && !id.isEmpty()) {
                ShoppingWidgetFile.checkItem(ctx, id);
            }
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, ShoppingWidgetProvider.class));
            for (int widgetId : ids) {
                ShoppingWidgetProvider.updateWidget(ctx, mgr, widgetId);
            }
        }
    }
}
