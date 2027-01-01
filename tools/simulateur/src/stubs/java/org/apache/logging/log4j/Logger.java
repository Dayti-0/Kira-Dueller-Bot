package org.apache.logging.log4j;

public class Logger {
    public static boolean isVerbose = false;
    private void say(String level, String m, Throwable t) { if (isVerbose || t != null) { System.err.println(level + " " + m); if (t != null) t.printStackTrace(); } }
    public void debug(String m) { }
    public void info(String m) { say("INFO", m, null); }
    public void warn(String m) { say("WARN", m, null); }
    public void warn(String m, Throwable t) { say("WARN", m, t); }
    public void error(String m) { say("ERROR", m, null); }
    public void error(String m, Throwable t) { say("ERROR", m, t); }
}
