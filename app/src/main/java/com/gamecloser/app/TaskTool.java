package com.gamecloser.app;

import android.content.ComponentName;
import android.content.Intent;
import android.os.IBinder;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Helper that runs as root OUTSIDE the app, started through app_process with this APK on the classpath:
 *
 *   CLASSPATH=/path/to/base.apk app_process /system/bin com.gamecloser.app.TaskTool list
 *   CLASSPATH=/path/to/base.apk app_process /system/bin com.gamecloser.app.TaskTool remove com.some.pkg
 *
 * "list" prints recent tasks, most recently used first, as "taskId|package".
 * "remove" deletes every Recents entry (task) belonging to the package.
 * It talks to the system's activity-task service, which only root/system callers are allowed to do.
 */
public final class TaskTool {
    private TaskTool() {}

    public static void main(String[] args) {
        try {
            if (args.length == 0) {
                System.out.println("usage: list | remove <package>");
                return;
            }
            Class<?> iface = Class.forName("android.app.IActivityTaskManager");
            Object atm = binderProxy();
            List<?> tasks = recentTasks(iface, atm);

            if (args[0].equals("list")) {
                for (Object t : tasks) {
                    System.out.println(taskId(t) + "|" + packageOf(t));
                }
            } else if (args[0].equals("remove") && args.length > 1) {
                Method remove = iface.getMethod("removeTask", int.class);
                int count = 0;
                for (Object t : tasks) {
                    if (args[1].equals(packageOf(t))) {
                        Object ok = remove.invoke(atm, taskId(t));
                        System.out.println("removed task " + taskId(t) + " -> " + ok);
                        count++;
                    }
                }
                System.out.println("removed_count=" + count);
            }
        } catch (Throwable e) {
            System.out.println("ERR " + e);
            if (e.getCause() != null) System.out.println("CAUSE " + e.getCause());
        }
    }

    private static Object binderProxy() throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) sm.getMethod("getService", String.class).invoke(null, "activity_task");
        Class<?> stub = Class.forName("android.app.IActivityTaskManager$Stub");
        return stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
    }

    private static List<?> recentTasks(Class<?> iface, Object atm) throws Exception {
        Method m = iface.getMethod("getRecentTasks", int.class, int.class, int.class);
        // maxNum=100, flags=RECENT_WITH_EXCLUDED, userId=0
        Object slice = m.invoke(atm, 100, 1, 0);
        return (List<?>) slice.getClass().getMethod("getList").invoke(slice);
    }

    private static int taskId(Object task) throws Exception {
        return task.getClass().getField("taskId").getInt(task);
    }

    private static String packageOf(Object task) {
        try {
            Intent base = (Intent) task.getClass().getField("baseIntent").get(task);
            ComponentName c = base != null ? base.getComponent() : null;
            if (c == null) c = (ComponentName) task.getClass().getField("realActivity").get(task);
            return c != null ? c.getPackageName() : "?";
        } catch (Throwable e) {
            return "?";
        }
    }
}
