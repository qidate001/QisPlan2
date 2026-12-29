package com.qidate.qisplan2.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.qidate.qisplan2.network.payload.TitleCardPayload;

/** 题名的中文输入、引号和网络长度边界。 */
public final class TitleCardCommandsTest {
    public static void run() {
        try {
            check("鬼画 人间都市", "鬼画", "人间都市");
            check("\"Chapter One\"  The Lost City", "Chapter One", "The Lost City");
            check("序章 \"第一 夜\"", "序章", "第一 夜");
            check("甲".repeat(32)+" "+"乙".repeat(64), "甲".repeat(32), "乙".repeat(64));
        } catch (CommandSyntaxException e) {
            throw new AssertionError(e);
        }
        for (String text : new String[]{"鬼画", "鬼画 \"\"", "甲 \"乙\"丙", "甲".repeat(33)+" 乙", "甲 "+"乙".repeat(65)}) {
            try {
                TitleCardCommands.parse(text);
                throw new AssertionError(text);
            } catch (CommandSyntaxException expected) {
                // 非法输入必须在发包前拒绝。
            }
        }
        System.out.println("Title card text and length checks passed");
    }

    private static void check(String text, String label, String name) throws CommandSyntaxException {
        if (!TitleCardCommands.parse(text).equals(new TitleCardPayload(label, name))) throw new AssertionError(text);
    }
}
