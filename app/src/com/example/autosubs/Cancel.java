package com.example.autosubs;

public class Cancel {
    public volatile boolean flag;

    public void check() {
        if (flag) throw new java.util.concurrent.CancellationException("Отменено");
    }
}
