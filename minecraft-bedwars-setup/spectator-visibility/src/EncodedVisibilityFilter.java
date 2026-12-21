package local.bedwarsfix;
import io.netty.buffer.ByteBuf;
import io.netty.channel.*;
import io.netty.util.ReferenceCountUtil;
import java.util.*;
/** Protocol 47, directly after the native packet encoder in outbound order,
 * before compression/framing/protocol translation. Also covers encoded TAB writes. */
@ChannelHandler.Sharable
public final class EncodedVisibilityFilter extends ChannelOutboundHandlerAdapter {
 final VisibilityFilter source;
 EncodedVisibilityFilter(VisibilityFilter source){this.source=source;}
 @Override public void write(ChannelHandlerContext ctx,Object msg,ChannelPromise promise)throws Exception{
  if(!(msg instanceof ByteBuf)){ctx.write(msg,promise);return;}
  ByteBuf input=(ByteBuf)msg,scan=input.duplicate();VisibilitySnapshot state=source.state;
  if(state.profiles.isEmpty()&&state.retained.isEmpty()&&state.entities.isEmpty()){ctx.write(msg,promise);return;}
  ByteBuf replacement=null;boolean drop=false;int removed=0;
  try{
   int packet=var(scan);
   if(packet==0x0c||packet==0x04){drop=state.entities.contains(var(scan));}
   else if(packet==0x38&&(!state.profiles.isEmpty()||!state.retained.isEmpty())){
    int action=var(scan),count=var(scan);if(action>=0&&action<=4&&count>=0&&count<=scan.readableBytes()/16){
     List<int[]> kept=new ArrayList<int[]>();
     for(int i=0;i<count;i++){
      int start=scan.readerIndex();UUID id=new UUID(scan.readLong(),scan.readLong());
      switch(action){
       case 0:string(scan);int properties=var(scan);if(properties<0||properties>scan.readableBytes()/3)throw new IllegalArgumentException("properties");for(int j=0;j<properties;j++){string(scan);string(scan);if(scan.readBoolean())string(scan);}var(scan);var(scan);if(scan.readBoolean())string(scan);break;
       case 1:case 2:var(scan);break;
       case 3:if(scan.readBoolean())string(scan);break;
       case 4:break;
       default:throw new IllegalArgumentException("action");
      }
      if((action==4?state.retained:state.profiles).contains(id))removed++;else kept.add(new int[]{start,scan.readerIndex()-start});
     }
     if(scan.isReadable())throw new IllegalArgumentException("trailing packet bytes");
     if(removed>0){if(kept.isEmpty())drop=true;else{replacement=ctx.alloc().buffer(input.readableBytes());put(replacement,packet);put(replacement,action);put(replacement,kept.size());for(int[] row:kept)replacement.writeBytes(input,row[0],row[1]);}}
    }
   }
  }catch(IndexOutOfBoundsException|IllegalArgumentException ex){if(replacement!=null){replacement.release();replacement=null;}drop=false;removed=0;}
  if(removed>0)source.tabRows.addAndGet(removed);
  if(drop){source.blocked.incrementAndGet();ReferenceCountUtil.release(msg);promise.trySuccess();return;}
  if(replacement!=null){ReferenceCountUtil.release(msg);ctx.write(replacement,promise);}else ctx.write(msg,promise);
 }
 static int var(ByteBuf b){int n=0;for(int i=0;i<5;i++){int v=b.readUnsignedByte();n|=(v&127)<<(i*7);if((v&128)==0)return n;}throw new IllegalArgumentException("varint");}
 static void put(ByteBuf b,int n){do{int bits=n&127;n>>>=7;b.writeByte(n==0?bits:bits|128);}while(n!=0);}
 static void string(ByteBuf b){int size=var(b);if(size<0||size>b.readableBytes())throw new IllegalArgumentException("string");b.skipBytes(size);}
}
