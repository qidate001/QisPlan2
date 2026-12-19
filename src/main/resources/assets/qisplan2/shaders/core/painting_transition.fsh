#version 150

uniform sampler2D OriginSampler;
uniform sampler2D DiffuseSampler;
uniform vec4 Travel; // ink, seconds, aspect, screen effect scale
uniform vec3 Style;  // revealing, monochrome destination, lightweight
in vec2 texCoord;
out vec4 fragColor;

float hash(vec2 p){
    vec3 q=fract(p.xyx*vec3(.1031,.1030,.0973));
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}

float wash(vec2 p){
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.0-2.0*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),
               mix(hash(i+vec2(0,1)),hash(i+1.0),f.x),f.y);
}

float grey(vec3 c){return dot(c,vec3(.299,.587,.114));}

vec3 sampleScene(sampler2D scene,vec2 uv){
    return texture(scene,clamp(uv,vec2(.0001),vec2(.9999))).rgb;
}

// Keep features of the actual view. Darken contours and let the ink bleed into lighter areas.
vec3 paint(sampler2D scene,vec2 uv,float a,float mono,float water,float grain){
    vec2 radius=vec2(1./Travel.z,1.)*smoothstep(0.,.84,a)*(.003+.006*water);
    vec2 dx=vec2(radius.x,0.),dy=vec2(0.,radius.y*.76);
    vec3 c=sampleScene(scene,uv);
    vec3 left=sampleScene(scene,uv-dx),right=sampleScene(scene,uv+dx);
    vec3 up=sampleScene(scene,uv+dy),down=sampleScene(scene,uv-dy);
    vec3 avg=.25*(left+right+up+down);
    if(Style.z<.5){
        avg=.5*avg+.125*(sampleScene(scene,uv+dx+dy)+sampleScene(scene,uv+dx-dy)
                    +sampleScene(scene,uv-dx+dy)+sampleScene(scene,uv-dx-dy));
    }
    vec3 blurred=mix(c,avg,.74*smoothstep(0.,.76,a));
    float light=grey(blurred);
    float stroke=length(vec2(grey(left-right),grey(up-down)));
    float line=.325*smoothstep(.095,.51,stroke)+.49*max(0.,grey(avg-c)-.031);
    float tone=smoothstep(.005,.79,light+.145*(water-.5));
    // Soft bands of diluted ink on textured paper.
    float band=tone*5.;
    tone=(floor(band)+smoothstep(.16,.84,fract(band)))*.2;
    float ink=clamp(.085+.895*tone-line+.033*grain,.025,.99);
    return mix(mix(blurred,vec3(light),mono),vec3(ink),smoothstep(.08,.87,a));
}

void main(){
    float a=Travel.x, t=Travel.y;
    vec2 aspect=vec2(Travel.z,1.);
    vec2 p=(texCoord-.5)*aspect;
    float grain=hash(floor(p*900.))-.5;
    float water=.56*wash(p*vec2(4.,7.)+vec2(-.11*t,.033*t))
               +.3*wash(p*vec2(12.,20.)+vec2(.06*t,4.))
               +.14*wash(p*vec2(64.,38.));
    float edge=length(texCoord-.5);
    vec2 drift=vec2(water-.5,wash(p*6.-.08*t)-.5);
    vec2 shift=drift*.041+p*(.024*sin(12.*edge-t*1.4)+.041);
    vec2 margin=min(texCoord,1.-texCoord);
    vec2 uv=texCoord+shift*smoothstep(0.,.92,a)*Travel.w*smoothstep(vec2(0.),vec2(.11),margin)/aspect;
    float mono=smoothstep(.0,.54,a);

    // Hold only the departure view while loading. Once ready, diffuse the new
    // scene through the ink before colour spreads outwards from the centre.
    float reveal=0.;
    if(Style.x>.5){
        float front=.12+.21*edge+.26*(water-.5);
        reveal=smoothstep(max(.0,front-.115),min(.49,front+.17),1.-a);
        mono=max(Style.y,smoothstep(.0,.34,a*(.68+.65*edge+.48*water)));
    }
    vec3 color=vec3(0.);
    if(reveal<1.)color=paint(OriginSampler,uv,a,mono,water,grain);
    if(reveal>0.)color=mix(color,paint(DiffuseSampler,uv,a,mono,water,grain),reveal);
    fragColor=vec4(color,1.);
}
