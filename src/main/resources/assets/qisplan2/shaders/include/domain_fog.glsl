// 可见长度决定消光距离，视线实际到达的最深处决定浓度和遮蔽上限。
// 从域外望向核心也会遇到浓雾，擦过边缘或被近景挡住时仍然通透。
// 在指数内调节密度，让近物仍有轮廓，较远的物体逐渐融进同一种雾色。
float qisDomainFog(float visible, float density, float variation, float radius, float distanceToSource, float fadeWidth) {
    float depth=max(0.0,radius-distanceToSource);
    float inward=clamp(depth/max(radius,0.0001),0.0,1.0);
    float core=inward*inward*(3.0-2.0*inward);
    // 边缘仍保留稀薄雾气，避免跨过边界时从浓雾突然变透明。
    float rim=fadeWidth>0.0?smoothstep(0.0,min(fadeWidth,max(radius,0.0001)),depth):1.0;
    // 外围长视线也要能透过雾看到地形。只减密度仍会在几十格后饱和成白墙。
    float radial=core*core;
    float scale=.022+.048*rim*core+.40*radial+2.73*radial*radial;
    float opacityLimit=mix(.32,.985,smoothstep(.06,.64,inward));
    return opacityLimit*(1.0-exp(-visible*density*variation*scale));
}
