package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Golemancy, second ability: the recovery jump after a hit swaps you with your nearest combat golem,
 * the mobs that were after you turn on it, and it takes less damage for a few seconds.
 */
public final class IronExchange extends PairAbility<IronExchange.Config> {
  private static final Id CUE = Id.adapt("agility/iron_exchange");
  private final AgilityMoves.KipSpotter kips = new AgilityMoves.KipSpotter(this, this::watchesKip, this::onKip);
  private final Map<UUID, Long> shielded = new ConcurrentHashMap<>();

  public IronExchange(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().resist, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerMoveEvent e) {
    kips.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerMoveEvent e) {
    kips.after(e);
  }

  private boolean watchesKip(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onKip(PlayerRef player) {
    GolemHandle golem = CombatGolems.nearest(player, byLevel(getConfig().rangeByLevel, getActiveLevel(player)));
    if (golem != null) {
      fire(player, golem.entity(), golem.entity().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof MobRef golem)) {
      return Outcome.MISSED;
    }
    Loc runnerAt = player.location();
    Loc golemAt = golem.location();
    if (!SafeTeleport.admits(this, player, player, golemAt) || !SafeTeleport.admits(this, player, golem, runnerAt)) {
      return Outcome.MISSED;
    }
    if (!SafeTeleport.moveEntity(this, player, golem, runnerAt) || !SafeTeleport.moveEntity(this, player, player,
        golemAt.withRotation(runnerAt.yaw(), runnerAt.pitch()))) {
      return Outcome.MISSED;
    }
    taunt(player, golem, runnerAt);
    shielded.put(golem.uuid(), AgilityMoves.now() + getConfig().resistTicks);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    addStat(player, "agility.iron_exchange.swaps", 1);
    cue(runnerAt, exchange(false, golem.height()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .sound(Sounds.ENTITY_IRON_GOLEM_STEP, 0.8F, 0.7F));
    cue(golemAt, exchange(true, player.height()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .sound(Sounds.BLOCK_ANVIL_LAND, 0.4F, 1.7F));
    return Outcome.QUIET;
  }

  private static FxCue exchange(boolean arrival, double height) {
    return new FxCue(CUE, FxArgs.builder().flag("arrival", arrival).number("height", height).build());
  }

  /** Every mob near the runner's old spot that was after the runner turns on the golem. */
  private void taunt(PlayerRef player, MobRef golem, Loc from) {
    double radius = getConfig().tauntRadius;
    for (EntityRef near : from.world().nearbyEntities(from.position(), radius, radius, radius)) {
      if (near instanceof MobRef mob && !mob.uuid().equals(golem.uuid()) && mob.target() != null
          && mob.target().uuid().equals(player.uuid()) && TargetRules.harmable(this, player, mob)) {
        mob.setTarget(golem);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || shielded.isEmpty() || !(e.entity() instanceof LivingRef golem)) {
      return;
    }
    Long until = shielded.get(golem.uuid());
    if (until == null) {
      return;
    }
    if (AgilityMoves.now() >= until) {
      shielded.remove(golem.uuid(), until);
      return;
    }
    e.setDamage(e.damage() * (1D - getConfig().resist));
  }

  @ConfigDescription("A recovery jump after a hit swaps you with your nearest combat golem, which takes on the mobs that were after you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far your combat golem can be at levels 1, 2 and 3, in blocks.", impact = "Higher values swap with golems farther away.")
    double[] rangeByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "How far from your old spot mobs are turned on the golem, in blocks.", impact = "Higher values pull in mobs that were farther away.")
    double tauntRadius = 8D;
    @ConfigDoc(value = "Share of damage the golem avoids after the swap.", impact = "Higher values make the golem tougher.")
    double resist = 0.5D;
    @ConfigDoc(value = "How long the golem takes less damage, in ticks.", impact = "Higher values keep the golem tough longer.")
    long resistTicks = 80L;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
