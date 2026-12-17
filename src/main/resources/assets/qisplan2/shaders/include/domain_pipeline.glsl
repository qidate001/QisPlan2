// 每个空间的前两列为调色和隔绝编号、可见度和启用标记。其余列由声明自动分配。
struct DomainSegment { vec3 origin; vec3 direction; vec4 geometry; float shape; vec2 span; float weight; };
struct DomainView { vec3 origin; vec3 direction; vec4 geometry; vec2 span; float visible; vec3 color; };
struct DomainSurface { vec3 color; float transmission; };
struct DomainState {
    float visible;
    /* STATE */
};
/* DEFINITIONS */

void prepareDomain(int index,out DomainState state){
    state.visible=0.0;
    /* PREPARE */
}

void accumulateDomain(int index,vec3 origin,vec3 direction,vec2 span,float weight,inout DomainState state){
    if(weight<=0.0)return;
    state.visible+=(span.y-span.x)*weight;
    DomainSegment seg=DomainSegment(origin,direction,texelFetch(DomainConflictGeometry,ivec2(0,index),0),
        texelFetch(DomainConflictGeometry,ivec2(1,index),0).z,span,weight);
    /* VOLUME */
}

vec3 composeDomain(int index,vec3 origin,vec3 direction,vec2 span,DomainState state,vec3 previous){
    if(state.visible<=0.0)return previous;
    DomainView view=DomainView(origin,direction,texelFetch(DomainConflictGeometry,ivec2(0,index),0),
        span,state.visible,texelFetch(AtmosphereData,ivec2(0,index),0).rgb);
    DomainSurface surface=DomainSurface(view.color,1.0);
    /* COMPOSITE */
    vec3 result=mix(previous,surface.color,1.0-surface.transmission);
    /* EMISSION */
    return mix(previous,result,texelFetch(AtmosphereData,ivec2(1,index),0).x);
}
