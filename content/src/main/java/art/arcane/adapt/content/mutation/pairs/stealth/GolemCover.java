package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Golemancy, second ability: a creature that would take you as its target while one of your golems
 * stands near takes the golem instead, so you stay hidden. Each creature is turned this way once in a while.
 */
public final class GolemCover extends PairAbility<GolemCover.Config> {
  static final Id CUE = StealthDeclarations.cue("golem_cover");

  private final Map<UUID, Long> turned = new ConcurrentHashMap<>();

  public GolemCover(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
    setInterval(1_000L);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().perMobMillis, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef player) || !(e.entity() instanceof MobRef mob)
        || getActiveLevel(player) <= 0 || mob.isDead() || TargetRules.claimed(mob)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Long until = turned.get(mob.uuid());
    if (until != null && until > now) {
      return;
    }
    GolemHandle golem = OwnedGolems.nearest(player, player.location(), byLevel(getConfig().radiusByLevel, getActiveLevel(player)),
        (GolemHandle handle) -> !handle.isDormant() && handle.entity() != null && handle.entity().isValid()
            && !handle.entity().isDead());
    if (golem == null || golem.entity().uuid().equals(mob.uuid())) {
      return;
    }
    if (fire(player, mob, mob.location(), false, new Turn(e, golem))) {
      turned.put(mob.uuid(), now + getConfig().perMobMillis);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Turn turn = context(Turn.class);
    if (turn == null) {
      return Outcome.MISSED;
    }
    MobRef golem = turn.golem().entity();
    turn.event().setTarget(golem);
    cue(golem.location(), new FxCue(CUE, FxArgs.builder().number("height", golem.height())
            .vector("from", turn.event().entity().location().position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        use.player(), (FxEmitter fx) -> fx.burst(Particles.SMOKE, 2, 0.25D).sound(Sounds.BLOCK_ANVIL_STEP, 0.4F, 1.4F));
    addStat(use.player(), "stealth.golem-cover.redirects", 1);
    return Outcome.QUIET;
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    turned.values().removeIf((Long until) -> until <= now);
  }

  @Override
  public void unregister() {
    turned.clear();
    super.unregister();
  }

  private record Turn(EntityTargetEvent event, GolemHandle golem) {
  }

  @ConfigDescription("A creature that spots you near one of your golems turns on the golem instead, and you stay hidden.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How near one of your awake golems must be to take a creature's attention at levels 1, 2 and 3, in blocks.", impact = "Higher values cover you from farther away.")
    double[] radiusByLevel = {12D, 16D, 24D};
    @ConfigDoc(value = "How long a creature turned onto a golem cannot be turned again, in milliseconds.", impact = "Higher values let a long fight find you sooner.")
    long perMobMillis = 10_000L;
  }
}
