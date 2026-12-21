package app.toolbox.tasks;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.RemoteViews;

/**
 * Home-screen widget that shows the shopping list, grouped Store → Category.
 * A separate widget type from the tasks one (its own entry in the widget
 * picker) sharing the same layouts — see widget_tasks.xml / widget_row.xml —
 * with the title/empty text overridden below rather than duplicated as XML.
 */
public class ShoppingWidgetProvider extends AppWidgetProvider {

    static void updateWidget(Context ctx, AppWidgetManager mgr, int widgetId) {
        RemoteViews views = new RemoteViews(ctx.getPackageName(), R.layout.widget_tasks);
        views.setTextViewText(R.id.widget_title, "Shopping");
        views.setTextViewText(R.id.widget_empty, "No items — open the app to sync");
        views.setContentDescription(R.id.widget_add, "Add shopping item");

        // Bind the collection to our RemoteViewsService (unique per widget id).
        Intent svc = new Intent(ctx, ShoppingWidgetService.class);
        svc.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        svc.setData(Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME)));
        views.setRemoteAdapter(R.id.widget_list, svc);
        views.setEmptyView(R.id.widget_list, R.id.widget_empty);

        // Tapping the header or empty state opens the app.
        Intent open = new Intent(ctx, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(
            ctx, widgetId, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_title, openPi);
        views.setOnClickPendingIntent(R.id.widget_empty, openPi);

        // The + button opens the app's shopping Add form (queued as a pending action).
        Intent add = new Intent(ctx, MainActivity.class);
        add.putExtra(MainActivity.EXTRA_PENDING_ACTION, "add-shopping");
        add.setAction("toolbox.add-shopping." + widgetId);
        PendingIntent addPi = PendingIntent.getActivity(
            ctx, widgetId + 400000, add,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_add, addPi);

        // Rows flow through a broadcast template; each row's fill-in intent says
        // whether it's a "check" (checkbox) or "open" (text) tap.
        Intent rowIntent = new Intent(ctx, ShoppingWidgetActionReceiver.class);
        rowIntent.setAction(ShoppingWidgetActionReceiver.ACTION_ROW);
        PendingIntent rowTemplate = PendingIntent.getBroadcast(
            ctx, widgetId + 500000, rowIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE
        );
        views.setPendingIntentTemplate(R.id.widget_list, rowTemplate);

        mgr.updateAppWidget(widgetId, views);
        mgr.notifyAppWidgetViewDataChanged(widgetId, R.id.widget_list);
    }

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] widgetIds) {
        for (int id : widgetIds) {
            updateWidget(ctx, mgr, id);
        }
    }
}
