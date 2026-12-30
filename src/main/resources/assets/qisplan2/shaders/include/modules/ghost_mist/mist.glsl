#moj_import <qisplan2:modules/ghost_mist/mist_path.glsl>
#moj_import <qisplan2:effects/noise.glsl>
// 三次噪声分别分配给宽雾团、倾斜的中层雾带和较近的薄纱。
// 以世界坐标为锚点，近层取样距离更短，移动视角时两层产生视差。
float mistBands(vec3 origin,vec3 direction,vec2 span) {
    float lengthInFog=span.y-span.x;
    vec3 farPoint=origin+direction*(span.x+min(lengthInFog*.64,27.0));
    vec3 nearPoint=origin+direction*(span.x+min(lengthInFog*.29,8.0));
    float cloud=noise(farPoint*.065+Time*vec3(.018,-.007,.011));
    float slope=dot(farPoint,vec3(.34,1.0,-.27));
    float band=noise(vec3(farPoint.x*.043+Time*.026,slope*.29+cloud*.84-Time*.039,farPoint.z*.055));
    float veil=noise(vec3(nearPoint.x*.13-Time*.041,
            dot(nearPoint,vec3(-.16,.62,.22))+band*.66+Time*.054,nearPoint.z*.10));
    return smoothstep(.19,.81,cloud*.28+band*.47+veil*.25);
}


void qisMistComposite(DomainView view,vec4 settings,vec4 state,inout DomainSurface surface){
    float variation=1.0,fogLight=1.0;
    if(settings.y>0.0){
        float bands=mistBands(view.origin,view.direction,view.span);
        variation=mix(1.0,.48+bands*1.04,settings.y);
        fogLight=mix(1.0,.82+.23*bands,settings.y);
    }
    float fog=qisDomainFog(state.x,settings.x,variation);
    surface.color*=mix(1.0,fogLight,fog);
    surface.transmission*=1.0-fog;
}
