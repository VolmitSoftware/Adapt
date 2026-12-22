package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.blocks.ExcavationFuel;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Excavation, third ability: a landed smash packs dirt, sand or gravel from your inventory onto you
 * as Absorption up to a cap. A new smash while it holds tops it back up instead of stacking, and when it runs out only
 * what this ability added is taken away.
 */
public final class EarthenMantle extends PairAbility<EarthenMantle.Config> {
  static final Id CUE = Id.adapt("kinetics/earthen_mantle");
  private static final String SLOT = "earthen-mantle";
  private static final Id CRUNCH = Id.minecraft("block.gravel.break");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Set<String> SOILS = Set.of("dirt", "sand", "red_sand", "gravel");
  private final Map<UUID, Mantle> mantles = new ConcurrentHashMap<>();

  public EarthenMantle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("packed_mud"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().absorptionByLevel, level) / 2D, 0), 1);
    statLore(v, Format.f(getConfig().fuel, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 1), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    for (UUID id : mantles.keySet()) {
      PlayerRef p = AdaptApi.platform().host().player(id);
      if (p != null) {
        strip(p);
      }
    }
    mantles.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), p.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    strip(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    mantles.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    double cap = byLevel(c.absorptionByLevel, use.level());
    double current = Math.max(0D, p.absorption());
    double gain = cap - current;
    if (gain <= 0D) {
      return Outcome.MISSED;
    }
    Id soil = soil(p);
    ExcavationFuel fuel = PairAbility.owned(FuelBlock.id(SkillExcavation.ID), ExcavationFuel.class);
    if (fuel == null || !fuel.spend(p, this, c.fuel)) {
      return Outcome.MISSED;
    }
    double ours = held(p) + gain;
    long until = AdaptApi.clock().millis() + (c.durationTicks * 50L);
    Mantle mantle = new Mantle(ours, until);
    mantles.put(p.uuid(), mantle);
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (p.hasAttribute(Attributes.MAX_ABSORPTION) || attributes.isEmulated(Attributes.MAX_ABSORPTION)) {
      attributes.applyTimed(p, getId().toString(), SLOT, Attributes.MAX_ABSORPTION, ours, AttributeOperation.ADD_VALUE,
          c.durationTicks);
    }
    p.setAbsorption(current + gain);
    AdaptApi.scheduler().runEntity(p, () -> expire(p, mantle), c.durationTicks);
    pack(p, soil, ours);
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** The absorption this ability still holds on the player: what it added, less what hits have eaten since. */
  double held(PlayerRef p) {
    Mantle mantle = mantles.get(p.uuid());
    if (mantle == null || mantle.until() < AdaptApi.clock().millis()) {
      return 0D;
    }
    return Math.min(mantle.points(), Math.max(0D, p.absorption()));
  }

  private void expire(PlayerRef p, Mantle mantle) {
    if (mantles.get(p.uuid()) == mantle) {
      strip(p);
    }
  }

  /** Takes away only the absorption this ability still holds and lowers the ceiling it raised. */
  private void strip(PlayerRef p) {
    Mantle mantle = mantles.remove(p.uuid());
    if (mantle == null) {
      return;
    }
    double absorption = Math.max(0D, p.absorption());
    p.setAbsorption(absorption - Math.min(mantle.points(), absorption));
    AdaptAttributeService.get().remove(p, getId().toString(), SLOT, Attributes.MAX_ABSORPTION);
  }

  /** The kind of earth the mantle is made of: the first dirt, sand or gravel stack in the inventory. */
  private static Id soil(PlayerRef p) {
    for (ItemRef item : p.inventory().contents()) {
      if (item != null && !item.isEmpty() && SOILS.contains(item.type().path())) {
        return item.type();
      }
    }
    return DIRT;
  }

  /** Clods of the spent earth fly up from the crater and settle on the player, with a gravel crunch. */
  private void pack(PlayerRef p, Id soil, double points) {
    BlockStateRef earth = AdaptApi.platform().host().items().blockState(soil);
    BlockStateRef state = earth != null ? earth : KineticsKit.ground(p).state();
    Loc feet = p.location();
    cue(feet, new FxCue(CUE, KineticsKit.args(this).id("block", soil).number("points", points).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(state), 12, 0D, 0.2D, 0D, 0.6D, 0.15D)
            .particle(Particles.blockCrack(state), 6, 0D, 1.0D, 0D, 0.3D, 0.02D)
            .sound(CRUNCH, 0.9F, 0.8F));
  }

  private record Mantle(double points, long until) {
  }

  @ConfigDescription("A landed mace smash packs dirt, sand or gravel from your inventory onto you as extra hearts for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Absorption the mantle tops you up to at levels 1, 2 and 3, in half hearts.", impact = "Higher values give more extra hearts.")
    double[] absorptionByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Dirt, sand or gravel spent per mantle.", impact = "Higher values cost more earth.")
    int fuel = 4;
    @ConfigDoc(value = "How long the mantle lasts, in ticks.", impact = "Higher values keep the extra hearts longer.")
    long durationTicks = 200L;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
