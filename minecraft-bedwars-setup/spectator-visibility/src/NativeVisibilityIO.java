package local.bedwarsfix;
import io.netty.channel.*;
import java.util.*;
import org.bukkit.entity.Player;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import net.minecraft.server.v1_8_R3.*;
import com.mojang.authlib.GameProfile;

final class NativeVisibilityIO implements VisibilityIO {
 private static final String HANDLER="bw_spectator_visibility_fix";
 final SpectatorVisibilityFix plugin;
 final Map<UUID,VisibilityFilter> filters=new HashMap<UUID,VisibilityFilter>();
 final Map<UUID,Channel> channels=new HashMap<UUID,Channel>();
 NativeVisibilityIO(SpectatorVisibilityFix plugin){this.plugin=plugin;}
 final Map<UUID,EncodedVisibilityFilter> encoded=new HashMap<UUID,EncodedVisibilityFilter>();
 public void update(Player p,VisibilitySnapshot snapshot){
  UUID id=p.getUniqueId();Channel channel=((CraftPlayer)p).getHandle().playerConnection.networkManager.channel;
  if(channels.get(id)!=null&&channels.get(id)!=channel)release(id);
  VisibilityFilter current=filters.get(id);
  if(current==null){current=new VisibilityFilter();filters.put(id,current);encoded.put(id,new EncodedVisibilityFilter(current));channels.put(id,channel);}
  current.state=snapshot;
  if(!installed(id)){final VisibilityFilter object=current;final EncodedVisibilityFilter raw=encoded.get(id);channel.eventLoop().execute(()->ensure(channel,object,raw));}
 }
 static final String ENCODED=HANDLER+"_encoded";
 static void ensure(Channel channel,VisibilityFilter object,EncodedVisibilityFilter raw){
  if(!channel.isOpen())return;ChannelPipeline pipe=channel.pipeline();
  if(pipe.get("encoder")==null)return;
  if(pipe.get(HANDLER)!=object){if(pipe.get(HANDLER)!=null)pipe.remove(HANDLER);pipe.addAfter("encoder",HANDLER,object);}
  if(pipe.get(ENCODED)!=raw){if(pipe.get(ENCODED)!=null)pipe.remove(ENCODED);pipe.addBefore("encoder",ENCODED,raw);}
  java.util.List<String> names=pipe.names();int encoder=names.indexOf("encoder");
  if(names.indexOf(ENCODED)!=encoder-1){pipe.remove(ENCODED);pipe.addBefore("encoder",ENCODED,raw);}
 }
 public void removeInfo(Player viewer,Set<UUID> ids){
  if(ids.isEmpty())return;
  PacketPlayOutPlayerInfo packet=new PacketPlayOutPlayerInfo();packet.setPlayerInfoAction(PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER);
  for(UUID id:ids)packet.getPlayersInfo().add(packet.new PlayerInfoData(new GameProfile(id,null),0,null,null));
  ((CraftPlayer)viewer).getHandle().playerConnection.sendPacket(packet);
 }
 public void restoreInfo(Player viewer,Player target){
  ((CraftPlayer)viewer).getHandle().playerConnection.sendPacket(new PacketPlayOutPlayerInfo(PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER,((CraftPlayer)target).getHandle()));
 }
 public void destroy(Player viewer,int id){((CraftPlayer)viewer).getHandle().playerConnection.sendPacket(new PacketPlayOutEntityDestroy(id));}
 public VisibilityFilter filter(UUID viewer){return filters.get(viewer);}
 boolean installed(UUID viewer){Channel c=channels.get(viewer);VisibilityFilter f=filters.get(viewer);if(c==null||f==null||c.pipeline().get(HANDLER)!=f||c.pipeline().get(ENCODED)!=encoded.get(viewer))return false;java.util.List<String> names=c.pipeline().names();return names.indexOf(ENCODED)==names.indexOf("encoder")-1;}
 public void release(UUID id){
  final VisibilityFilter filter=filters.remove(id);final EncodedVisibilityFilter raw=encoded.remove(id);final Channel channel=channels.remove(id);
  if(filter==null)return;filter.state=VisibilitySnapshot.EMPTY;
  if(channel!=null&&channel.isOpen())channel.eventLoop().execute(()->{if(channel.pipeline().get(HANDLER)==filter)channel.pipeline().remove(HANDLER);if(channel.pipeline().get(ENCODED)==raw)channel.pipeline().remove(ENCODED);});
 }
 public void close(){for(UUID id:new ArrayList<UUID>(filters.keySet()))release(id);}
}
