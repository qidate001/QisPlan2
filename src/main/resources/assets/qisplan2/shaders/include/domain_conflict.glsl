// 所有标准鬼域效果共享的空间归属契约；不包含具体厉鬼名称。
uniform sampler2D DomainConflictGeometry;
uniform sampler2D DomainConflictCuts;
uniform int DomainConflictCount;
uniform int DomainConflictIndex;

bool qisDomainContains(int index, vec3 point, bool core) {
    vec4 geometry=texelFetch(DomainConflictGeometry,ivec2(0,index),0);
    vec4 properties=texelFetch(DomainConflictGeometry,ivec2(1,index),0);
    vec3 offset=point-geometry.xyz;
    if(properties.z<0.5)offset.y=0.0;
    if(core)geometry.w*=properties.y;
    return geometry.w>0.0 && dot(offset,offset)<=geometry.w*geometry.w;
}
bool qisDomainOwns(int index,vec3 point) {
    if(!qisDomainContains(index,point,false))return false;
    for(int other=0;other<DomainConflictCount;other++) {
        // 蓝通道只扣掉对方核心，透明通道保留自己的核心。红通道仍为总开关。
        vec4 cut=texelFetch(DomainConflictCuts,ivec2(other,index),0);
        if(cut.r>0.5 && qisDomainContains(other,point,cut.b>0.5)
                && !(cut.a>0.5 && qisDomainContains(index,point,true)))return false;
    }
    return true;
}
float qisDomainWeightFor(int index, vec3 point) {
    if(index<0 || !qisDomainOwns(index,point))return 0.0;
    if(DomainConflictCount==1)return 1.0;
    vec4 own=texelFetch(DomainConflictGeometry,ivec2(1,index),0);
    float total=0.0;int count=0;
    for(int other=0;other<DomainConflictCount;other++) {
        vec4 properties=texelFetch(DomainConflictGeometry,ivec2(1,other),0);
        // properties.w 是同帧稳定的来源分组；自身计入分母，同源的其他鬼域不削弱本域。
        if(texelFetch(DomainConflictCuts,ivec2(other,index),0).g>0.5 && (other==index || properties.w!=own.w) && qisDomainOwns(other,point)){total+=properties.x;count++;}
    }
    return total>0.0 ? own.x/total : 1.0/float(max(1,count));
}
float qisDomainWeight(vec3 point) { return qisDomainWeightFor(DomainConflictIndex, point); }
// 取得每个球体/圆柱与视线的交点，用实际几何边界分段，不用固定步长采样。
vec2 qisDomainInterval(int index,vec3 origin,vec3 direction, bool core) {
    vec4 geometry=texelFetch(DomainConflictGeometry,ivec2(0,index),0);
    vec3 offset=origin-geometry.xyz,ray=direction;
    vec4 properties=texelFetch(DomainConflictGeometry,ivec2(1,index),0);
    if(core)geometry.w*=properties.y;
    if(properties.z<0.5){offset.y=0.0;ray.y=0.0;}
    float a=dot(ray,ray),b=dot(offset,ray),c=dot(offset,offset)-geometry.w*geometry.w;
    if(geometry.w<=0.0)return vec2(1e30);
    if(a<1e-12)return c<=0.0?vec2(-1e30,1e30):vec2(1e30);
    float discriminant=b*b-a*c;
    if(discriminant<0.0)return vec2(1e30);
    float root=sqrt(max(0.0,discriminant));return vec2((-b-root)/a,(-b+root)/a);
}
vec2 qisDomainInterval(int index,vec3 origin,vec3 direction) {
    return qisDomainInterval(index,origin,direction,false);
}
// 核心只有发生同级侵入时才引入第二对交点。标准、轻量及独立效果共用分段。
float qisNextBoundary(vec3 origin,vec3 direction,float cursor,float end) {
    float nearest=end;
    for(int i=0;i<DomainConflictCount;i++) {
        vec2 span=qisDomainInterval(i,origin,direction);
        if(span.x>cursor+.00001)nearest=min(nearest,span.x);
        if(span.y>cursor+.00001)nearest=min(nearest,span.y);
        if(texelFetch(DomainConflictGeometry,ivec2(1,i),0).y>0.0) {
            vec2 core=qisDomainInterval(i,origin,direction,true);
            if(core.x>cursor+.00001)nearest=min(nearest,core.x);
            if(core.y>cursor+.00001)nearest=min(nearest,core.y);
        }
    }
    return nearest;
}
// 可供独立后处理调用的光程接口，不依赖具体视觉效果。
float qisConflictLengthFor(int domainIndex,vec3 origin,vec3 direction,float start,float end) {
    if(DomainConflictCount<=0)return max(0.0,end-start);
    float total=0.0;
    float cursor=start;
    // 每个域含核心最多提供四个交点；区间内归属与强度比例恒定，因此积分是精确的。
    for(int step=0;step<DomainConflictCount*4+2 && cursor<end;step++) {
        float next=qisNextBoundary(origin,direction,cursor,end);
        float weight=qisDomainWeightFor(domainIndex,origin+direction*((cursor+next)*0.5));
        total+=(next-cursor)*weight;
        cursor=next;
    }
    return total;
}

float qisConflictLength(vec3 origin,vec3 direction,float start,float end) {
    return qisConflictLengthFor(DomainConflictIndex,origin,direction,start,end);
}
