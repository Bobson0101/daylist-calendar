package com.daylist.app;

import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;
import java.util.ArrayList;
import java.util.List;

public final class MemoWidgetService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Factory(getApplicationContext());
    }

    static final class Factory implements RemoteViewsFactory {
        private final Context context;
        private List<Task> memos = new ArrayList<>();

        Factory(Context context) {
            this.context = context;
        }

        @Override
        public void onCreate() {
            onDataSetChanged();
        }

        @Override
        public void onDataSetChanged() {
            memos = TaskStore.get(context).allMemos();
        }

        @Override
        public void onDestroy() {
            memos = new ArrayList<>();
        }

        @Override
        public int getCount() {
            return memos.size();
        }

        @Override
        public RemoteViews getViewAt(int position) {
            return position >= 0 && position < getCount() ? TodayWidgetProvider.memoRow(context, memos.get(position)) : null;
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
            return position >= 0 && position < getCount() ? memos.get(position).id : -1;
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }
    }
}
