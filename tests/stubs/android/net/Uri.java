package android.net;

/** Test stand-in: a text wrapper with value equality. */
public class Uri {
    private final String s;
    private Uri(String s) { this.s = s; }
    public static Uri parse(String s) { return new Uri(s); }
    public static Uri fromFile(java.io.File f) { return new Uri("file://" + f.getPath()); }
    public String getPath() { return s.replaceFirst("^[a-z]+://", ""); }
    @Override public boolean equals(Object o) { return o instanceof Uri && ((Uri) o).s.equals(s); }
    @Override public int hashCode() { return s.hashCode(); }
    @Override public String toString() { return s; }
}
