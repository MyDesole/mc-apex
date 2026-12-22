package local.bedwarsfix;
import java.util.*;
/** Independent entity hiding, external spectator tab suppression and dead fighter tab retention. */
final class VisibilitySnapshot {
 static final VisibilitySnapshot EMPTY=new VisibilitySnapshot(Collections.<Integer>emptySet(),Collections.<UUID>emptySet());
 final Set<Integer> entities;final Set<UUID> profiles,hiddenProfiles,retained;
 VisibilitySnapshot(Set<Integer> entities,Set<UUID> profiles){this(entities,profiles,profiles,Collections.<UUID>emptySet());}
 VisibilitySnapshot(Set<Integer> entities,Set<UUID> profiles,Set<UUID> hidden,Set<UUID> retained){this.entities=Collections.unmodifiableSet(new HashSet<Integer>(entities));this.profiles=copy(profiles);this.hiddenProfiles=copy(hidden);this.retained=copy(retained);}
 static Set<UUID> copy(Set<UUID> ids){return Collections.unmodifiableSet(new HashSet<UUID>(ids));}
}
