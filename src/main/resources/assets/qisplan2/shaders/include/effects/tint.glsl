// 透射率相乘，避免多次读取和绘制场景。
void qisTintComposite(DomainView view,vec4 settings,vec4 state,inout DomainSurface surface){
    surface.transmission*=1.0-settings.x*clamp(view.visible*.8/max(view.geometry.w,.0001),0.0,1.0);
}
