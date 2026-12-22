package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.content.mutation.pairs.PairAbility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.rift.RiftAnchors;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;


/**
 * Rift leading Discovery, first ability: a structure in your Atlas can be made a waystone, an anchor without a block
 * with a cap of its own that is travelled to from the anchor menu for one pearl after a short channel, across
 * dimensions from the top level. The structure's name shows on arrival.
 */
public final class Waystones extends Signature<Waystones.Config> implements Omniscience.StructureAction {
  private static final Id ARRIVAL_CUE = Id.adapt("rift/waystone_arrival");
  private final Map<UUID, Omniscience.Structure> making = new ConcurrentHashMap<>();
  private final Predicate<PlayerRef> keeper = (PlayerRef player) -> usable() && getActiveLevel(player) > 0;

  public Waystones(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("lodestone"));
    requires(PocketRealm.ID);
    Omniscience.addStructureAction(this);
    PocketRealm.addWaystoneKeeper(keeper);
    PocketRealm.waystoneRules(getId(), (PlayerRef player) -> capOf(player), (PlayerRef player) -> getConfig().channelMillis,
        (PlayerRef player) -> getActiveLevel(player) >= getConfig().crossDimensionLevel);
  }

  @Override
  public void unregister() {
    Omniscience.removeStructureAction(this);
    PocketRealm.removeWaystoneKeeper(keeper);
    PocketRealm.waystoneRules(getId(), (PlayerRef player) -> 0, (PlayerRef player) -> 0L, (PlayerRef player) -> false);
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, allowed(level), 1);
  }

  @Override
  public long cooldownMillis(int level) {
    return 0L;
  }

  @Override
  public @Nullable Text label(PlayerRef player, Omniscience.Structure structure) {
    PocketRealm realm = realm();
    if (realm == null || getActiveLevel(player) <= 0 || realm.anchorCap(player) <= 0) {
      return null;
    }
    return realm.waystone(player, structure.id()) == null
        ? Text.key("adapt.tool.discovery.explorers_atlas.make_waystone") : Text.key("adapt.tool.discovery.explorers_atlas.remove_waystone");
  }

  @Override
  public void run(PlayerRef player, Omniscience.Structure structure) {
    PocketRealm realm = realm();
    if (realm == null) {
      return;
    }
    RiftAnchors.Anchor existing = realm.waystone(player, structure.id());
    if (existing != null) {
      realm.removeWaystone(player, existing);
      return;
    }
    making.put(player.uuid(), structure);
    try {
      fire(player, null, null, false);
    } finally {
      making.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    making.remove(e.player().uuid());
  }

  /** A trip to a waystone lands in its column: the structure's name shows where the player arrives. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    PocketRealm realm = realm();
    if (e.isCancelled() || realm == null || getActiveLevel(player) <= 0 || RiftTeleports.kind(e) != RiftTeleports.Kind.TRAVEL) {
      return;
    }
    for (RiftAnchors.Anchor anchor : realm.anchors(player)) {
      if (anchor.blockless() && anchor.name() != null && anchor.worldId().equals(e.to().world().uid())
          && anchor.x() == e.to().blockX() && anchor.z() == e.to().blockZ()) {
        HudStatus.show(player, TextFormat.AQUA + anchor.name());
        arrivalCue(e.to(), player);
        return;
      }
    }
  }

  private void arrivalCue(Loc at, PlayerRef player) {
    cue(at.add(0D, 1D, 0D), FxCue.of(ARRIVAL_CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      fx.ring(Particles.END_ROD, 0.8D, 12, 0D).chord(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.2F, Sounds.ENTITY_ENDERMAN_TELEPORT, 0.3F, 1.6F);
      RiftCues.ringRig(this, at, player, 0.3D, 1.1D);
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Omniscience.Structure structure = making.get(player.uuid());
    PocketRealm realm = realm();
    WorldRef world = structure == null ? null : AdaptApi.platform().host().world(structure.worldId());
    if (structure == null || realm == null || world == null) {
      return Outcome.MISSED;
    }
    int max = allowed(use.level());
    int set = 0;
    for (RiftAnchors.Anchor anchor : realm.anchors(player)) {
      if (anchor.blockless()) {
        set++;
      }
    }
    if (set >= max) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.rift.anchor.waystones_full").withMarkup("max", String.valueOf(max)).resolve());
      return Outcome.MISSED;
    }
    Loc spot = new Loc(world, structure.x(), structure.y(), structure.z());
    return realm.addWaystone(player, spot, structure.id(), structure.name()) == null ? Outcome.MISSED : Outcome.INSTANT;
  }

  private @Nullable PocketRealm realm() {
    return PairAbility.owned(Id.adapt("rift/upgrade/pocket_realm"), PocketRealm.class);
  }

  int allowed(int level) {
    return Math.max(1, PairAbility.byLevel(getConfig().waystonesByLevel, level));
  }

  private int capOf(PlayerRef player) {
    int level = getActiveLevel(player);
    return level <= 0 ? 0 : allowed(level);
  }

  @ConfigDescription("Structures in your Atlas can be made waystones you travel to from the Rift Eye, apart from your Rift Anchors.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Waystones a player may keep at levels 1, 2 and 3; they never count against the Rift Anchor cap.", impact = "Higher values allow more waystones.")
    int[] waystonesByLevel = {8, 16, 24};
    @ConfigDoc(value = "How long a waystone trip channels before the player arrives, in milliseconds.", impact = "Higher values make the trip slower and easier to interrupt.")
    long channelMillis = 2_000L;
    @ConfigDoc(value = "Level from which a waystone in another dimension can be reached.", impact = "Lower values open dimension travel sooner.")
    int crossDimensionLevel = 3;
  }
}
