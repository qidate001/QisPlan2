// 三维格子里的纸灰。每层只查询视线上一个格子，格子边界前已完全淡出。
// 不把整片球面压到一个平面，避免掠射方向出现折返的镜像和超长的纸条。
vec3 paperSeed(vec3 cell){
    vec3 p=fract(cell*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yxz+33.33);
    return fract((p.xxy+p.yxx)*p.zyx);
}

vec3 paperWorld(vec3 rgb,vec3 origin,vec3 ray,float start,float visible,bool lite){
    float gray=dot(rgb,vec3(.299,.587,.114));
    vec3 ink=mix(vec3(.06,.058,.055),vec3(.91,.90,.87),smoothstep(.0,1.0,gray));
    ink=mix(ink,vec3(.74,.73,.71),.42*(1.0-exp(-visible*.056)));
    // 前景缓慢翻转，远处的层密度逐渐增加。按深度裁掉地形背后的纸灰。
    for(int i=0;i<8;i++){
        if(lite && i>=4)break;
        float layer=float(i)*(lite?1.85:1.0);
        float d=1.65+layer*(.62+.135*layer);
        if(visible<d-.45)break;
        float scale=1.65+.17*layer;
        float t=Time*(.58+.045*layer);
        vec3 drift=vec3(.36*sin(t+layer),t+.17*layer,.31*cos(.81*t-layer));
        // 分开计算整数和局部坐标，远离原点的分区也能保留纸屑的细节。
        vec3 base=origin*scale;
        vec3 local=fract(base)+ray*((start+d)*scale)+drift;
        vec3 rnd=paperSeed(mod(floor(base)+floor(local),4096.0)+layer*17.0);
        vec3 delta=fract(local)-.5-(rnd-.5)*.36;
        float radius2=dot(delta,delta);
        if(radius2>.09)continue;
        // 在垂直视线的局部平面上度量纸片。翻转只改变可见宽度，不会无限放大。
        float angle=6.283185*rnd.x+t*(.65+rnd.z);
        vec3 side=cross(ray,vec3(sin(angle),rnd.y-.5,cos(angle)));
        float len2=dot(side,side);
        side*=inversesqrt(max(len2,.0001));
        vec2 q=vec2(dot(delta,side),dot(delta,cross(ray,side)));
        float turn=sin(1.83*t+6.283185*rnd.y);
        float size=.068+.078*rnd.z;
        q.x+=.17*q.y*turn;
        vec2 edge=abs(q)-size*vec2(.13+.54*abs(turn),1.0);
        float aa=.005+.0018*layer;
        float flake=1.0-smoothstep(-aa,aa,max(edge.x,edge.y));
        flake*=1.0-smoothstep(.036,.09,radius2);
        flake*=smoothstep(.0001,.015,len2)*smoothstep(d-.45,d+.4,visible);
        float shade=mix(.075,.985,rnd.y)+.06*turn;
        ink=mix(ink,vec3(shade),flake*(.98-.043*layer));
    }
    return mix(rgb,ink,smoothstep(.0,1.4,visible));
}
