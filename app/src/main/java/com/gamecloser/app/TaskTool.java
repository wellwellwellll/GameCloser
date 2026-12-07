package com.gamecloser.app;

import android.content.ComponentName;
import android.content.Intent;
import android.os.IBinder;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Helper that runs as root OUTSIDE the app, started through app_process with this APK on the classpath:
 *
 *   CLASSPATH=/path/to/base.apk app_process /system/bin com.gamecloser.app.TaskTool <command> ...
 *
 *   list                        recent tasks, most recently used first: "taskId|package|display"
 *   remove <pkg>                delete every Recents entry of the package
 *   close <pkg> [frontendPkg]   one-shot close in a single JVM start:
 *       1. if the frontend already has a window on the SAME display as the app (or as Game Closer),
 *          raise it (never moves anything between screens) so the launcher doesn't show
 *       2. remove the app's windows (like the app exiting itself)
 *       3. force-stop the app
 *
 * IMPORTANT: the privileged service only returns the FIRST LINE of output, so everything is printed
 * on ONE line, with " ; " between items.
 */
public final class TaskTool {
    private TaskTool() {}

    private static final StringBuilder OUT = new StringBuilder();

    private static void say(String s) {
        if (OUT.length() > 0) OUT.append(" ; ");
        OUT.append(s);
    }

    public static void main(String[] args) {
        try {
            run(args);
        } catch (Throwable e) {
            say("ERR " + e);
            if (e.getCause() != null) say("CAUSE " + e.getCause());
        }
        System.out.println(OUT);
    }

    private static void run(String[] args) throws Exception {
        if (args.length == 0) {
            say("usage: list | remove <package> | close <package> [frontend]");
            return;
        }
        Class<?> iface = Class.forName("android.app.IActivityTaskManager");
        Object atm = taskService();
        List<?> tasks = recentTasks(iface, atm);

        if (args[0].equals("list")) {
            for (Object t : tasks) say(taskId(t) + "|" + packageOf(t) + "|" + displayId(t));
        } else if (args[0].equals("remove") && args.length > 1) {
            removeTasks(iface, atm, tasks, args[1]);
        } else if (args[0].equals("close") && args.length > 1) {
            String pkg = args[1];
            String front = args.length > 2 ? args[2] : null;

            // Snapshot of every window before anything changes: task|package|display
            StringBuilder snap = new StringBuilder();
            for (Object t : tasks) {
                if (snap.length() > 0) snap.append(", ");
                snap.append(taskId(t)).append('|').append(packageOf(t)).append('|').append(displayId(t));
            }
            say("tasks[" + snap + "]");

            if (front != null) {
                // The screen to protect: the one the game is on (fall back to ours).
                int display = -1;
                for (Object t : tasks) {
                    if (pkg.equals(packageOf(t)) && displayId(t) >= 0) {
                        display = displayId(t);
                        break;
                    }
                }
                if (display < 0) {
                    for (Object t : tasks) {
                        if ("com.gamecloser.app".equals(packageOf(t)) && displayId(t) >= 0) {
                            display = displayId(t);
                            break;
                        }
                    }
                }
                say("display=" + display);

                boolean fronted = false;
                for (Object t : tasks) {
                    if (front.equals(packageOf(t)) && displayId(t) == display) {
                        fronted = moveToFront(iface, atm, taskId(t));
                        say("front task " + taskId(t) + (fronted ? " moved" : " FAILED"));
                        if (fronted) break;
                    }
                }
                // Never launch or move the frontend to another screen.
                if (!fronted) say("frontend has no window on that screen; left untouched");
            }

            // Remove the window FIRST, like the app exiting itself, then kill what is left.
            removeTasks(iface, atm, tasks, pkg);
            say("force=" + (forceStop(pkg) ? "ok" : "fail"));
        }
    }

    private static void removeTasks(Class<?> iface, Object atm, List<?> tasks, String pkg) throws Exception {
        Method remove = iface.getMethod("removeTask", int.class);
        int count = 0;
        for (Object t : tasks) {
            if (pkg.equals(packageOf(t))) {
                Object ok = remove.invoke(atm, taskId(t));
                say("removed " + taskId(t) + "=" + ok);
                count++;
            }
        }
        say("removed_count=" + count);
    }

    private static Object service(String name, String stubClass) throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) sm.getMethod("getService", String.class).invoke(null, name);
        return Class.forName(stubClass).getMethod("asInterface", IBinder.class).invoke(null, binder);
    }

    private static Object taskService() throws Exception {
        return service("activity_task", "android.app.IActivityTaskManager$Stub");
    }

    private static boolean forceStop(String pkg) {
        try {
            Object am = service("activity", "android.app.IActivityManager$Stub");
            Class<?> amIface = Class.forName("android.app.IActivityManager");
            for (Method m : amIface.getMethods()) {
                if (!m.getName().equals("forceStopPackage")) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 2) {
                    m.invoke(am, pkg, 0);
                    return true;
                }
                if (p.length == 3) {
                    Object third = p[2] == String.class ? (Object) "gamecloser" : (Object) Integer.valueOf(0);
                    m.invoke(am, pkg, 0, third);
                    return true;
                }
            }
        } catch (Throwable e) {
            say("force_err " + e + (e.getCause() != null ? " / " + e.getCause() : ""));
        }
        return false;
    }

    private static boolean moveToFront(Class<?> iface, Object atm, int id) {
        for (Method m : iface.getMethods()) {
            if (!m.getName().equals("moveTaskToFront") || m.getParameterTypes().length != 5) continue;
            for (String caller : new String[]{"android", "com.android.shell"}) {
                try {
                    m.invoke(atm, null, caller, id, 0, null);
                    return true;
                } catch (Throwable e) {
                    say("move_err " + e + (e.getCause() != null ? " / " + e.getCause() : ""));
                }
            }
        }
        return false;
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

    private static int displayId(Object task) {
        try {
            return task.getClass().getField("displayId").getInt(task);
        } catch (Throwable e) {
            return -1;
        }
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
