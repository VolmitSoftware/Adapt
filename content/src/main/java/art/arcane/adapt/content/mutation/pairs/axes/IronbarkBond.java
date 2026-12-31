package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Golemancy, second ability: while one of your golems stands near you, part of every hit you take moves
 * onto its iron hide at a discount, and every axe kill heals the crew.
 */
public final class IronbarkBond extends PairAbility<IronbarkBond.Config> {
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id GENERIC = Id.minecraft("generic");
  private final Map<UUID, Long> cued = new ConcurrentHashMap<>();

  public IronbarkBond(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dark_oak_wood"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    cued.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || e.cause() == DamageCause.VOID || e.cause() == DamageCause.KILL || e.cause() == DamageCause.SUICIDE) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef player = e.killer();
    if (player == null || getActiveLevel(player) <= 0
        || !(AxesKit.countsAsAxe(player, player.inventory().mainHand()) || AxesKit.isThrownAxe(e.directDamager()))
        || OwnedGolems.ownedBy(e.entity(), player.uuid())) {
      return;
    }
    fire(player, null, player.location(), Mutations.farmed(player, e.entity()), e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    cued.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    EntityDamageEvent hit = context(EntityDamageEvent.class);
    if (hit != null) {
      return share(player, hit, use.level());
    }
    return context(EntityDeathEvent.class) == null ? Outcome.MISSED : mend(player, use.level());
  }

  private Outcome share(PlayerRef player, EntityDamageEvent hit, int level) {
    Config c = getConfig();
    GolemHandle bond = OwnedGolems.nearest(player, player.location(), c.range,
        (GolemHandle golem) -> AxesGolems.alive(golem) && AxesGolems.healthShare(golem.entity()) >= c.floor);
    if (bond == null) {
      return Outcome.MISSED;
    }
    MobRef golem = bond.entity();
    double moved = hit.damage() * byLevel(c.shareByLevel, level);
    double taken = Math.min(moved * c.hideRatio, Math.max(0D, golem.health() - c.leaveHealth));
    if (moved <= 0D) {
      return Outcome.MISSED;
    }
    hit.setDamage(hit.damage() - moved);
    if (taken > 0D) {
      golem.damage(taken, GENERIC);
    }
    bark(player, golem, false);
    return Outcome.QUIET;
  }

  private Outcome mend(PlayerRef player, int level) {
    Config c = getConfig();
    double heal = byLevel(c.healByLevel, level);
    boolean mended = false;
    for (GolemHandle bond : OwnedGolems.within(player, player.location(), c.healRange, AxesGolems::alive)) {
      MobRef golem = bond.entity();
      if (golem.health() >= golem.maxHealth()) {
        continue;
      }
      golem.heal(heal);
      bark(player, golem, true);
      mended = true;
    }
    return mended ? Outcome.QUIET : Outcome.MISSED;
  }

  /** Bark creeps over the golem; a golem hit again inside the spacing shows nothing new. */
  private void bark(PlayerRef player, MobRef golem, boolean heal) {
    long now = AdaptApi.clock().millis();
    Long last = cued.get(golem.uuid());
    if (last != null && now - last < getConfig().cueSpacingMillis) {
      return;
    }
    if (cued.size() > getConfig().trackedGolems) {
      cued.clear();
    }
    cued.put(golem.uuid(), now);
    Loc at = golem.location();
    AxesKit.cue(this, golem, AxesDeclarations.CUE_BARK_BOND, FxArgs.builder().flag("heal", heal).build(), FxPriority.COMBAT, player,
        () -> fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, player)
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(OAK_LOG)), 8, 0D, golem.height() * 0.5D, 0D, 0.4D, 0.05D)
            .sound(Sounds.BLOCK_WOOD_BREAK, 0.5F, 0.7F));
  }

  @ConfigDescription("Part of every hit you take moves to your nearest golem, and axe kills heal your golems.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each hit you take that moves to the nearest golem at levels 1, 2 and 3.", impact = "Higher values put more of every hit on the golem.")
    double[] shareByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Health each golem near you heals per axe kill at levels 1, 2 and 3.", impact = "Higher values mend the crew faster.")
    double[] healByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Share of the moved damage the golem takes.", impact = "Higher values cost the golem more of what you shed.")
    double hideRatio = 0.5D;
    @ConfigDoc(value = "Blocks around you the nearest golem is found in.", impact = "Higher values reach golems farther off.")
    double range = 12D;
    @ConfigDoc(value = "Blocks around you whose golems an axe kill heals.", impact = "Higher values mend golems farther off.")
    double healRange = 16D;
    @ConfigDoc(value = "Share of its health a golem must keep to take moved damage.", impact = "Higher values spare weak golems sooner.")
    double floor = 0.25D;
    @ConfigDoc(value = "Health a golem is left with at least when it takes moved damage.", impact = "Higher values keep a bonded golem from dying of your hits.")
    double leaveHealth = 1D;
    @ConfigDoc(value = "Milliseconds before the same golem shows its bark again.", impact = "Higher values draw fewer bark effects.")
    long cueSpacingMillis = 400L;
    @ConfigDoc(value = "Most golems whose bark spacing is remembered before it is reset.", impact = "Higher values remember more golems.")
    int trackedGolems = 64;
  }
}
