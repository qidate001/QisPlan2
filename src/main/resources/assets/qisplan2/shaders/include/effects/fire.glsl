#moj_import <qisplan2:effects/noise.glsl>
// 稀疏、向上流动的火舌；两次低频噪声扭曲细长的火幕，不用整屏绿色雾代替火焰。
vec2 flameField(vec3 point, vec4 geometry, vec3 settings) {
    vec3 p=point*settings.y;
    p.y-=Time*settings.z*.8;
    float warp=noise(p*vec3(.62,.24,.62));
    float strand=noise(p*vec3(1.6,.32,1.6)+vec3(warp*2.1,0.0,warp*1.7));
    float tongue=pow(max(0.0,1.0-abs(strand-.56)*7.5),3.0);
    float rise=.5+.5*sin(p.y*2.0+warp*9.0);
    tongue*=smoothstep(.22,.85,rise);
    // 三维边界噪声和渐隐：从任何方向看都不出现规则的有色球壳。
    float edge=1.0-smoothstep(.72,.98,length(point-geometry.xyz)/max(geometry.w,.001));
    float cloud=smoothstep(.30,.69,warp);
    return vec2(tongue, pow(tongue,.4)*.12)*cloud*edge*settings.x;
}

// 每段只在真实归属范围内采样，内层挖去的空间不会泄漏外层火光。
void qisFireVolume(DomainSegment seg,vec4 settings,inout vec4 state){
    vec2 light=vec2(0.0);
    for(int i=0;i<6;i++){
        float t=mix(seg.span.x,seg.span.y,(float(i)+.5)/6.0);
        light+=flameField(seg.origin+seg.direction*t,seg.geometry,settings.xyz);
    }
    state.xy+=light/6.0*(1.0-exp(-(seg.span.y-seg.span.x)*.055))*seg.weight;
}

// 先合成表面，再叠加发光亮核与辉光。
void qisFireEmission(DomainView view,vec4 settings,vec4 state,inout vec3 result){
    float core=clamp(state.x*2.8,0.0,.9);
    vec3 hot=mix(view.color,vec3(1.0),.45)*core+view.color*min(state.y*2.5,.35);
    result=result*(1.0-core*.3)+hot;
}
