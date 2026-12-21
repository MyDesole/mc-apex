package local.bedwarsfix;
import io.netty.channel.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.v1_8_R3.*;

/** Last outbound filter before the native encoder. No Bukkit calls on the network thread. */
@ChannelHandler.Sharable
public final class VisibilityFilter extends ChannelDuplexHandler {
 private static final Field EQUIPMENT_ID;
 static{try{EQUIPMENT_ID=PacketPlayOutEntityEquipment.class.getDeclaredField("a");EQUIPMENT_ID.setAccessible(true);}catch(ReflectiveOperationException ex){throw new ExceptionInInitializerError(ex);}}
 volatile VisibilitySnapshot state=VisibilitySnapshot.EMPTY;
 final AtomicLong blocked=new AtomicLong(),tabRows=new AtomicLong();
 @Override public void write(ChannelHandlerContext ctx,Object message,ChannelPromise promise)throws Exception{
  VisibilitySnapshot snapshot=state;
  int id=-1;
  if(message instanceof PacketPlayOutNamedEntitySpawn)id=((PacketPlayOutNamedEntitySpawn)message).getEntityId();
  else if(message instanceof PacketPlayOutEntityEquipment)id=EQUIPMENT_ID.getInt(message);
  if(id!=-1&&snapshot.entities.contains(id)){blocked.incrementAndGet();promise.trySuccess();return;}
  if(message instanceof PacketPlayOutPlayerInfo&&(!snapshot.profiles.isEmpty()||!snapshot.retained.isEmpty())){
   PacketPlayOutPlayerInfo packet=(PacketPlayOutPlayerInfo)message;
   {Set<UUID> denied=packet.getPlayerInfoAction()==PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER?snapshot.retained:snapshot.profiles;
    List<PacketPlayOutPlayerInfo.PlayerInfoData> kept=new ArrayList<PacketPlayOutPlayerInfo.PlayerInfoData>();int removed=0;
    for(PacketPlayOutPlayerInfo.PlayerInfoData row:packet.getPlayersInfo()){
     if(row!=null&&row.a()!=null&&denied.contains(row.a().getId()))removed++;else kept.add(row);
    }
    if(removed>0){
     tabRows.addAndGet(removed);
     if(kept.isEmpty()){blocked.incrementAndGet();promise.trySuccess();return;}
     // A TAB plugin may reuse one packet for several viewers. Never mutate that packet/list.
     PacketPlayOutPlayerInfo copy=new PacketPlayOutPlayerInfo();copy.setPlayerInfoAction(packet.getPlayerInfoAction());copy.getPlayersInfo().addAll(kept);message=copy;
    }
   }
  }
  ctx.write(message,promise);
 }
}
