export type Area = { x:number; y:number; w:number; h:number }
export const atlas: Record<string,{ base:Area; outer:Area }> = {
  head:{ base:{x:0,y:0,w:32,h:16},outer:{x:32,y:0,w:32,h:16} },
  body:{ base:{x:16,y:16,w:24,h:16},outer:{x:16,y:32,w:24,h:16} },
  rightArm:{ base:{x:40,y:16,w:16,h:16},outer:{x:40,y:32,w:16,h:16} },
  leftArm:{ base:{x:32,y:48,w:16,h:16},outer:{x:48,y:48,w:16,h:16} },
  rightLeg:{ base:{x:0,y:16,w:16,h:16},outer:{x:0,y:32,w:16,h:16} },
  leftLeg:{ base:{x:16,y:48,w:16,h:16},outer:{x:0,y:48,w:16,h:16} },
}
export const whole: Area = { x:0,y:0,w:64,h:64 }
export const contains = (a:Area,x:number,y:number) => x>=a.x && x<a.x+a.w && y>=a.y && y<a.y+a.h
export function line(x0:number,y0:number,x1:number,y1:number,draw:(x:number,y:number)=>void) {
  const dx=Math.abs(x1-x0), dy=-Math.abs(y1-y0)
  const sx=x0<x1?1:-1, sy=y0<y1?1:-1
  let err=dx+dy
  for(;;){
    draw(x0,y0)
    if(x0===x1&&y0===y1)break
    const next=2*err
    if(next>=dy){err+=dy;x0+=sx}
    if(next<=dx){err+=dx;y0+=sy}
  }
}
export function fill(image:Uint8ClampedArray,x:number,y:number,color:number[],area:Area=whole) {
  if(!contains(area,x,y))return
  const start=(y*64+x)*4, first=image.slice(start,start+4)
  if(first.every((v,i)=>v===color[i]))return
  const visited=new Set<number>(), queue:[[number,number],...[number,number][]]=[[x,y]]
  while(queue.length){
    const [px,py]=queue.pop()!
    if(!contains(area,px,py))continue
    const index=(py*64+px)*4
    if(visited.has(index))continue
    visited.add(index)
    if(!first.every((v,i)=>v===image[index+i]))continue
    image.set(color,index)
    queue.push([px-1,py],[px+1,py],[px,py-1],[px,py+1])
  }
}
export function normalizeSkin(ctx:CanvasRenderingContext2D,img:HTMLImageElement){
  ctx.clearRect(0,0,64,64);ctx.drawImage(img,0,0)
  if(img.height!==32)return
  const faces=[
    [4,16,4,4,20,48],[8,16,4,4,24,48],[0,20,4,12,24,52],[4,20,4,12,20,52],[8,20,4,12,16,52],[12,20,4,12,28,52],
    [44,16,4,4,36,48],[48,16,4,4,40,48],[40,20,4,12,40,52],[44,20,4,12,36,52],[48,20,4,12,32,52],[52,20,4,12,44,52],
  ]
  for(const [x,y,w,h,dx,dy] of faces){
    ctx.save();ctx.translate(dx+w,dy);ctx.scale(-1,1);ctx.drawImage(img,x,y,w,h,0,0,w,h);ctx.restore()
  }
}
