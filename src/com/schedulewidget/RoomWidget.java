package com.schedulewidget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;

public class RoomWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { ScheduleWidget.updateAll(c); }
    @Override public void onEnabled(Context c) { ScheduleWidget.updateAll(c); }
    @Override public void onDisabled(Context c) { ScheduleWidget.updateAll(c); }
    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, android.os.Bundle o) { ScheduleWidget.updateAll(c); }
}
