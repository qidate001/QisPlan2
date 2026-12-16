package com.qidate.qisplan2.client;

/**
 * 一个鬼雨领域的渲染源。
 *
 * 保存世界坐标、领域半径和该来源的雨线可见度。
 */
public record GhostRainSource(
        double x,
        double z,
        double radius,
        float visibility
) {
}