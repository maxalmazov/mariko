package com.example.autosubs;

import java.io.DataInputStream;
import java.io.File;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/** Everything FFmpegKit calls in the replaced smart-exception library exists: otherwise FFmpeg does not load on a phone at all. */
public class BundledFfmpegTest {
    public static void main(String[] a) throws Exception {
        File jar = new File("libs/ffmpeg/x/classes.jar");
        int n = 0;
        try (JarFile j = new JarFile(jar)) {
            for (Enumeration<JarEntry> e = j.entries(); e.hasMoreElements(); ) {
                JarEntry x = e.nextElement();
                if (x.getName().endsWith(".class")) try (DataInputStream in = new DataInputStream(j.getInputStream(x))) { n += check(in, x.getName()); }
            }
        }
        if (n < 2) throw new AssertionError("no calls found, the test looks in a wrong place: " + n);
        System.out.println("BundledFfmpegTest ok: " + n);
    }

    /** Reads the constant pool of a class file and looks for the methods of com.arthenica.smartexception. */
    private static int check(DataInputStream in, String name) throws Exception {
        in.readInt();
        in.readInt();
        int n = in.readUnsignedShort(), found = 0;
        int[] tag = new int[n], p = new int[n], q = new int[n];
        String[] s = new String[n];
        for (int i = 1; i < n; i++) {
            tag[i] = in.readUnsignedByte();
            switch (tag[i]) {
                case 1: s[i] = in.readUTF(); break;
                case 3: case 4: in.readInt(); break;
                case 5: case 6: in.readLong(); i++; break;
                case 7: case 8: case 16: case 19: case 20: p[i] = in.readUnsignedShort(); break;
                case 15: in.readUnsignedByte(); in.readUnsignedShort(); break;
                default: p[i] = in.readUnsignedShort(); q[i] = in.readUnsignedShort();
            }
        }
        for (int i = 1; i < n; i++) if ((tag[i] == 10 || tag[i] == 11) && s[p[p[i]]].startsWith("com/arthenica/smartexception/")) {
            String owner = s[p[p[i]]].replace('/', '.'), method = s[p[q[i]]], type = s[q[q[i]]];
            boolean ok = false;
            for (java.lang.reflect.Method m : Class.forName(owner, false, BundledFfmpegTest.class.getClassLoader()).getMethods())
                ok |= m.getName().equals(method) && java.lang.invoke.MethodType.methodType(m.getReturnType(), m.getParameterTypes()).toMethodDescriptorString().equals(type);
            if (!ok) throw new AssertionError(name + " needs " + owner + "." + method + type);
            found++;
        }
        return found;
    }
}
