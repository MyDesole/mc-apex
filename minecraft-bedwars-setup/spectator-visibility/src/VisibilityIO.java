package local.bedwarsfix;
import java.util.*;
import org.bukkit.entity.Player;
interface VisibilityIO {
 void update(Player viewer,VisibilitySnapshot snapshot);
 void removeInfo(Player viewer,Set<UUID> ids);
 void restoreInfo(Player viewer,Player target);
 void destroy(Player viewer,int id);
 void release(UUID viewer);
 void close();
 VisibilityFilter filter(UUID viewer);
}
