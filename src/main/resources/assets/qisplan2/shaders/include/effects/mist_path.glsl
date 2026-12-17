// u 是归一化的径向深度平方差，边界为 0，源头为 1。
// 外沿薄纱平滑消退，中层和核心分别用三次、八次曲线，避免硬切透明度上限。
vec4 qisFogProfile(vec4 u,float fade) {
    u=clamp(u,0.0,1.0);
    vec4 square=u*u;
    vec4 fourth=square*square;
    return .01*smoothstep(0.0,fade,u)+.16*square*u+3.03*fourth*fourth;
}

// 在已裁剪且归属本域的区间内累积雾量。八点高斯积分对称成两组向量，
// 只计算径向多项式，不重复采样纹理或噪声，也不随鬼域半径增加步数。
float qisFogPath(vec4 geometry,float shape,vec3 middle,vec3 ray,float span,float fadeWidth) {
    vec3 offset=middle-geometry.xyz;
    if(shape<.5){offset.y=0.0;ray.y=0.0;}
    float radius=max(geometry.w,.0001);
    offset/=radius;
    ray*=.5*span/radius;
    vec4 nodes=vec4(.18343464,.52553241,.79666648,.96028986);
    vec4 weights=vec4(.18134189,.15685332,.11119052,.05061427);
    vec4 evenPart=1.0-dot(offset,offset)-dot(ray,ray)*nodes*nodes;
    vec4 oddPart=2.0*dot(offset,ray)*nodes;
    float fade=clamp(2.0*fadeWidth/radius,.0001,1.0);
    return span*dot(weights,qisFogProfile(evenPart+oddPart,fade)+qisFogProfile(evenPart-oddPart,fade));
}

// 雾量先沿视线相加，最后才换算成遮蔽比例，避免分段边界产生突变。
float qisDomainFog(float path,float density,float variation) {
    return .985*(1.0-exp(-path*density*variation));
}

void qisMistVolume(DomainSegment seg,vec4 settings,inout vec4 state){
    float lengthInFog=seg.span.y-seg.span.x;
    vec3 point=seg.origin+seg.direction*((seg.span.x+seg.span.y)*.5);
    state.x+=seg.weight*qisFogPath(seg.geometry,seg.shape,point,seg.direction,lengthInFog,settings.z);
}
