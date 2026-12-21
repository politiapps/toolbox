package app.toolbox.tasks;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.List;

/** Supplies the row views for a shopping widget's ListView from the cached snapshot. */
public class ShoppingWidgetService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new ShoppingWidgetFactory(getApplicationContext());
    }

    static final class ShoppingWidgetFactory implements RemoteViewsService.RemoteViewsFactory {
        private final Context ctx;
        private List<ShoppingWidgetCache.Item> items = java.util.Collections.emptyList();

        ShoppingWidgetFactory(Context ctx) {
            this.ctx = ctx;
        }

        @Override
        public void onCreate() {
            items = ShoppingWidgetCache.items(ctx);
        }

        @Override
        public void onDataSetChanged() {
            items = ShoppingWidgetCache.items(ctx);
        }

        @Override
        public void onDestroy() {
            items = java.util.Collections.emptyList();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public RemoteViews getViewAt(int position) {
            RemoteViews row = new RemoteViews(ctx.getPackageName(), R.layout.widget_row);
            if (position < 0 || position >= items.size()) return row;
            ShoppingWidgetCache.Item item = items.get(position);

            if (item.header) {
                row.setViewVisibility(R.id.row_header, View.VISIBLE);
                row.setViewVisibility(R.id.row_task, View.GONE);
                row.setTextViewText(R.id.row_header, item.text.toUpperCase());
                // A store header takes its own accent; the category beneath it is
                // deliberately quieter so the two levels read as one grouping, not two.
                row.setTextColor(R.id.row_header,
                    item.storeLevel ? WidgetTheme.sectionAccent(item.groupKey) : WidgetTheme.FAINT);
                row.setInt(R.id.row_header, "setBackgroundResource", 0);
                return row;
            }

            row.setViewVisibility(R.id.row_header, View.GONE);
            row.setViewVisibility(R.id.row_task, View.VISIBLE);
            row.setTextViewText(R.id.row_text, item.text);

            row.setInt(R.id.row_task, "setBackgroundResource", 0);
            // No priority ramp for shopping items — the spine gutter stays reserved
            // (so rows still align with the tasks widget's) but unpainted.
            row.setInt(R.id.row_spine, "setBackgroundColor", Color.TRANSPARENT);

            if (item.quantity != null && !item.quantity.isEmpty()) {
                row.setViewVisibility(R.id.row_due, View.VISIBLE);
                row.setTextViewText(R.id.row_due, item.quantity);
                row.setTextColor(R.id.row_due, WidgetTheme.UPCOMING);
                row.setInt(R.id.row_due, "setBackgroundResource", 0);
            } else {
                row.setViewVisibility(R.id.row_due, View.GONE);
            }
            row.setViewVisibility(R.id.row_priority, View.GONE);
            row.setInt(R.id.row_priority, "setBackgroundResource", 0);

            // Tapping the checkbox checks the item off; tapping the text opens the app.
            Intent check = new Intent();
            check.putExtra(ShoppingWidgetActionReceiver.EXTRA_ACTION, ShoppingWidgetActionReceiver.ACTION_CHECK);
            check.putExtra(ShoppingWidgetActionReceiver.EXTRA_ID, item.id);
            row.setOnClickFillInIntent(R.id.row_check, check);

            Intent open = new Intent();
            open.putExtra(ShoppingWidgetActionReceiver.EXTRA_ACTION, ShoppingWidgetActionReceiver.ACTION_OPEN);
            row.setOnClickFillInIntent(R.id.row_open, open);
            return row;
        }

        @Override
        public RemoteViews getLoadingView() {
            return null;
        }

        @Override
        public int getViewTypeCount() {
            return 1;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public boolean hasStableIds() {
            return false;
        }
    }
}
