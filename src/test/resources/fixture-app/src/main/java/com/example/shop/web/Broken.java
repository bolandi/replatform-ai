package com.example.shop.web;

/** Names the scanner cannot place: they must be reported, not dropped. */
public class Broken {
    public Object call() {
        return mystery.run();
    }

    public Missing type() {
        return null;
    }

    public void local() {
        helper();
    }
}
