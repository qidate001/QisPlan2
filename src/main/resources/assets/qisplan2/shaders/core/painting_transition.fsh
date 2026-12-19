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
    bool arriving=Style.x>.5;
    vec2 aspect=vec2(Travel.z,1.);
    vec2 p=(texCoord-.5)*aspect;
    float edge=length(texCoord-.5);
    float grain=hash(floor(p*900.))-.5;

    // Nested flowing washes dissolve the silhouettes, including at the centre.
    // The same field runs continuously across the swap and while chunks load.
    vec2 flow=vec2(wash(p*3.7+vec2(-.17,.09)*t),
                   wash(p*4.1+vec2(.12,.07)*t+8.))-.5;
    vec2 q=p+.24*flow;
    vec2 ripple=vec2(wash(q*7.+.11*t),wash(q*8.-.14*t+21.))-.5;
    q+=.075*ripple;
    float water=.62*wash(q*vec2(3.,4.)+vec2(-.12*t,.05*t))
               +.26*wash(q*vec2(11.,16.)+vec2(.07*t,4.))
               +.12*wash(q*vec2(51.,32.));
    float veil=smoothstep(.53,.985,a+.18*(water-.5)*sin(3.141593*a));
    float pigment=.16+.70*smoothstep(.18,.78,water)+.055*grain;
    if(veil>=1.){
        fragColor=vec4(vec3(pigment),1.);
        return;
    }

    // Push into the point under the crosshair. Do not run the zoom backwards
    // on arrival. Only the ink swirls unwind over the live destination.
    float push=arriving?0.:smoothstep(0.,1.,a);
    float twist=smoothstep(.24,.965,a);
    float angle=Travel.w*twist*(.78*exp(-3.2*dot(p,p))+.53*flow.y);
    float cs=cos(angle),sn=sin(angle);
    vec2 bent=mat2(cs,sn,-sn,cs)*p;
    bent+=Travel.w*((.035*a+.47*twist*twist)*flow+.16*twist*ripple);
    float zoom=1.+Travel.w*(1.75*push*push+.36*twist);
    vec2 uv=.5+bent/(aspect*zoom);
    // Keep the edges continuous where the rotating sample leaves the view.
    uv=1.-abs(1.-uv);
    uv=abs(uv);

    float mono=arriving?max(Style.y,smoothstep(.0,.36,a*(.66+.66*edge+.5*water)))
                       :smoothstep(.0,.51,a);
    vec3 color;
    if(arriving)color=paint(DiffuseSampler,uv,a,mono,water,grain);
    else color=paint(OriginSampler,uv,a,mono,water,grain);
    fragColor=vec4(mix(color,vec3(pigment),veil),1.);
}
