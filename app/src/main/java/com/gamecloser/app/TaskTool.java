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
 *   list                                   recent tasks, most recently used first: "taskId|package|display"
 *   remove <pkg>                           delete every Recents entry of the package
 *   close <pkg> [frontendPkg [component]]  one-shot close in a single JVM start:
 *       1. if the frontend already has a window on the SAME display as the app, raise it above the app
 *          (never moves anything between screens) so the system launcher doesn't show when the app dies
 *       2. force-stop the app
 *       3. remove the app's Recents entries
 */
public final class TaskTool {
    private TaskTool() {}

    public static void main(String[] args) {
        try {
            if (args.length == 0) {
                System.out.println("usage: list | remove <package> | close <package> [frontend [component]]");
                return;
            }
            Class<?> iface = Class.forName("android.app.IActivityTaskManager");
            Object atm = taskService();
            List<?> tasks = recentTasks(iface, atm);

            if (args[0].equals("list")) {
                for (Object t : tasks) {
                    System.out.println(taskId(t) + "|" + packageOf(t) + "|" + displayId(t));
                }
            } else if (args[0].equals("remove") && args.length > 1) {
                removeTasks(iface, atm, tasks, args[1]);
            } else if (args[0].equals("close") && args.length > 1) {
                String pkg = args[1];
                String front = args.length > 2 ? args[2] : null;

                // Snapshot of every window before anything changes (for diagnostics): task|package|display
                for (Object t : tasks) {
                    System.out.println("task " + taskId(t) + "|" + packageOf(t) + "|" + displayId(t));
                }

                if (front != null) {
                    int gameDisplay = -1;
                    for (Object t : tasks) {
                        if (pkg.equals(packageOf(t)) && displayId(t) >= 0) {
                            gameDisplay = displayId(t);
                            break;
                        }
                    }
                    System.out.println("game_display=" + gameDisplay);

                    boolean fronted = false;
                    for (Object t : tasks) {
                        if (front.equals(packageOf(t))) {
                            System.out.println("front_task " + taskId(t) + " display=" + displayId(t));
                            if (displayId(t) == gameDisplay && moveToFront(iface, atm, taskId(t))) {
                                System.out.println("front moved " + taskId(t));
                                fronted = true;
                            }
                        }
                    }
                    // Never launch or move the frontend to another screen: screens stay exactly as they are.
                    if (!fronted) System.out.println("frontend has no window on the game's screen; left untouched");
                }

                // Remove the window FIRST, like the app exiting itself: whatever is underneath (the frontend)
                // is revealed immediately. Only then kill what is left of the process.
                removeTasks(iface, atm, tasks, pkg);
                System.out.println("force=" + (forceStop(pkg) ? "ok" : "fail"));
            }
        } catch (Throwable e) {
            System.out.println("ERR " + e);
            if (e.getCause() != null) System.out.println("CAUSE " + e.getCause());
        }
    }

    private static void removeTasks(Class<?> iface, Object atm, List<?> tasks, String pkg) throws Exception {
        Method remove = iface.getMethod("removeTask", int.class);
        int count = 0;
        for (Object t : tasks) {
            if (pkg.equals(packageOf(t))) {
                Object ok = remove.invoke(atm, taskId(t));
                System.out.println("removed task " + taskId(t) + " -> " + ok);
                count++;
            }
        }
        System.out.println("removed_count=" + count);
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
            System.out.println("force_err " + e + (e.getCause() != null ? " / " + e.getCause() : ""));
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
                } catch (Throwable ignored) {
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
