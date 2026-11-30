package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryTrailblazer;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSurfaceSkate;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Discovery, third ability: Surface Skate glides faster in biomes Trailblazer has logged. */
public final class MappedGround extends PairAbility<MappedGround.Config> {
  private static final String SLOT = "mapped-ground";
  private static final int CHECK_TICKS = 10;
  private final Map<UUID, Boolean> boosted = playerState();

  public MappedGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cartography_table"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (p.ticksLived() % CHECK_TICKS != 0) {
      return;
    }
    boolean wanted = getActiveLevel(p) > 0 && skating(p) && mapped(p);
    if (wanted && !boosted.containsKey(p.uuid())) {
      fire(p, null, p.location(), false);
    } else if (!wanted && boosted.remove(p.uuid()) != null) {
      AdaptAttributeService.get().remove(p, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    boosted.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    boosted.put(p.uuid(), Boolean.TRUE);
    AdaptAttributeService.get().apply(p, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED,
        byLevel(getConfig().speedByLevel, use.level()), AttributeOperation.ADD_MULTIPLIED_TOTAL);
    return Outcome.INSTANT;
  }

  private static boolean skating(PlayerRef p) {
    Id key = AdaptAttributeService.get().modifierKey(KineticsSurfaceSkate.ID.toString(), "slide");
    return p.hasAttribute(Attributes.FRICTION_MODIFIER) && p.modifier(Attributes.FRICTION_MODIFIER, key) != null;
  }

  private boolean mapped(PlayerRef p) {
    if (KineticsKit.learned(DiscoveryTrailblazer.ID, p) <= 0) {
      return false;
    }
    PlayerProfile profile = getPlayer(p);
    Id biome = p.world().blockAt(p.location()).biome();
    return profile != null && biome != null && profile.stat("discovery.trailblazer.biome." + biome) > 0;
  }

  @ConfigDescription("Surface Skate glides faster in biomes your Trailblazer has already logged.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra speed while skating on mapped ground at levels 1, 2 and 3, as a share.", impact = "Higher values make known ground faster to cross.")
    double[] speedByLevel = {0.1D, 0.2D, 0.3D};
  }
}
