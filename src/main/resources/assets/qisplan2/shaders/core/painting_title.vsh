#version 150
in vec3 Position;
uniform vec2 Panel;
out vec2 point;
void main(){
    point=Position.xy*vec2(250.,-90.);
    gl_Position=vec4(Position.xy*Panel+vec2(0.,.34),0.,1.);
}
