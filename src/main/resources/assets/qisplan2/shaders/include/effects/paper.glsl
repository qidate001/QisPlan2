// 灰白纸面和远处的雾化。实际纸灰由世界空间的天气批次绘制。
vec3 paperTone(vec3 rgb,float visible){
    float gray=dot(rgb,vec3(.299,.587,.114));
    vec3 ink=mix(vec3(.06,.058,.055),vec3(.91,.90,.87),smoothstep(.0,1.0,gray));
    ink=mix(ink,vec3(.74,.73,.71),.42*(1.0-exp(-visible*.056)));
    return mix(rgb,ink,smoothstep(.0,1.4,visible));
}
