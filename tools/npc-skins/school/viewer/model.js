// Classic 4px mesh. UVs use the top-left pixel of each unfolded box.
function model(data,width,height,yaw,pitch,walk,outer=true) {
  const img=new Uint8ClampedArray(width*height*4), zbuf=new Float32Array(width*height).fill(-100);
  const a=yaw*Math.PI/180,b=pitch*Math.PI/180, c=Math.cos(a), s=Math.sin(a),cb=Math.cos(b),sb=Math.sin(b);
  const scale=Math.min(height/37,width/26);
  function box(cx,cy,cz,px,py,pz,w,h,d,u,v,dist,angle,roll) {
    const rx=Math.cos(angle), sx=Math.sin(angle), cr=Math.cos(roll),sr=Math.sin(roll);
    function proj([x,y,z]) {
      let v=(y-py)*rx-z*sx, t=(y-py)*sx+z*rx+pz;
      let X=(x-px)*cr-v*sr+px,Y=(x-px)*sr+v*cr+py-16,Z=-X*s+t*c;
      return [width/2+(X*c+t*s)*scale,height*.5-(Y*cb-Z*sb)*scale,Z*cb+Y*sb];
    }
    const x=cx-w/2-dist, X=cx+w/2+dist, y=cy-h/2-dist,Y=cy+h/2+dist,z=cz-d/2-dist,Z=cz+d/2+dist;
    // Rasterize each visible face at texel precision, depth-testing base and overlay together.
    function face(p,q,r,U,V,W,H,shade) {
      let [ax,ay,az]=proj(p),[bx,by,bz]=proj(q),[dx,dy,dz]=proj(r);
      bx-=ax;by-=ay;bz-=az;dx-=ax;dy-=ay;dz-=az;
      let det=bx*dy-by*dx;
      if(det<.001)return;
      const x0=Math.max(0,Math.floor(ax+Math.min(0,bx)+Math.min(0,dx))),x1=Math.min(width,Math.ceil(ax+Math.max(0,bx)+Math.max(0,dx)));
      const y0=Math.max(0,Math.floor(ay+Math.min(0,by)+Math.min(0,dy))),y1=Math.min(height,Math.ceil(ay+Math.max(0,by)+Math.max(0,dy)));
      for(let j=y0;j<y1;j++) for(let i=x0;i<x1;i++){
        const u1=((i+.5-ax)*dy-(j+.5-ay)*dx)/det, v1=((j+.5-ay)*bx-(i+.5-ax)*by)/det;
        if(u1<0 || u1>=1 || v1<0 || v1>=1)continue;
        const k=i+j*width,t=az+u1*bz+v1*dz;
        // Preserve the first surface on the coplanar jacket / sleeve boundary.
        if(zbuf[k]>=t-1e-5)continue;
        const index=((V+Math.floor(v1*H))*64+U+Math.floor(u1*W))*4;
        if(data[index+3]<128)continue;
        zbuf[k]=t;
        for(let l=0;l<3;l++)img[k*4+l]=data[index+l]*shade;
        img[k*4+3]=255;
      }
    }
    face([x,Y,Z],[X,Y,Z],[x,y,Z],u+d,v+d,w,h,.99);
    face([X,Y,z],[x,Y,z],[X,y,z],u+d+w+d,v+d,w,h,.97);
    face([x,Y,z],[x,Y,Z],[x,y,z],u,v+d,d,h,.81);
    face([X,Y,Z],[X,Y,z],[X,y,Z],u+d+w,v+d,d,h,.84);
    face([x,Y,z],[X,Y,z],[x,Y,Z],u+d,v,w,d,1.08);
    face([x,y,Z],[X,y,Z],[x,y,z],u+d+w,v,w,d,.67);
  }
  function part(x,y,pivot,w,h,d,u,v,i,j,tilt=0,roll=0) {
    box(x,y,0,x,pivot,0,w,h,d,u,v,0,tilt,roll);
    if(outer)box(x,y,0,x,pivot,0,w,h,d,i,j,d===8?.5:.25,tilt,roll);
  }
  part(0,28,24,8,8,8,0,0,32,0);
  part(0,18,24,8,12,4,16,16,16,32);
  part(-6,18,22,4,12,4,40,16,40,32,walk,-.048);
  part(6,18,22,4,12,4,32,48,48,48,-walk,.048);
  part(-2,6,12,4,12,4,0,16,0,32,-walk);
  part(2,6,12,4,12,4,16,48,0,48,walk);
  return img;
}
