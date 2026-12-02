package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Hunter, third ability: a sprint jump that lands beside a mob you hit in the last few seconds pounces
 * on it, and your next hit on it carries several Predator Focus stacks at once.
 */
public final class QuarryPounce extends PairAbility<QuarryPounce.Config> {
  private static final Id CUE_MARK = Id.adapt("agility/quarry_mark");
  private static final Id CUE_LAND = Id.adapt("agility/quarry_land");
  private static final Rgb HUNT = new Rgb(200, 60, 40);
  private final Map<UUID, Quarry> quarries = playerState();
  private final Map<UUID, Boolean> wasOnGround = playerState();
  private final Map<UUID, Boolean> sprintJumping = playerState();
  private final Map<UUID, UUID> pounced = playerState();

  public QuarryPounce(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stacksByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || e.entity() instanceof PlayerRef || getActiveLevel(player) <= 0) {
      return;
    }
    if (target.uuid().equals(pounced.get(player.uuid()))) {
      pounced.remove(player.uuid());
      e.setDamage(e.damage() + (byLevel(getConfig().stacksByLevel, getActiveLevel(player)) * getConfig().damagePerStack));
    }
    quarries.put(player.uuid(), new Quarry(target, AgilityMoves.now()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    boolean ground = player.isOnGround();
    Boolean before = wasOnGround.put(id, ground);
    if (before == null || quarries.isEmpty()) {
      return;
    }
    if (before && !ground && player.isSprinting()) {
      sprintJumping.put(id, true);
      return;
    }
    if (!before && ground && sprintJumping.remove(id) != null) {
      Quarry quarry = quarries.get(id);
      if (quarry != null && quarry.target().isValid() && AgilityMoves.now() - quarry.at() <= getConfig().memoryTicks
          && quarry.target().location().distanceSquared(player.location())
          <= getConfig().landingBlocks * getConfig().landingBlocks && getActiveLevel(player) > 0) {
        fire(player, quarry.target(), quarry.target().location(), false);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    pounced.put(use.player().uuid(), target.uuid());
    PlayerRef player = use.player();
    if (MarkPort.current().renders(player)) {
      int ticks = (int) getConfig().memoryTicks;
      MarkPort.current().entity(getId().toString(), target.uuid().toString(), player, target, MarkStyle.outline(HUNT), ticks);
      MarkPort.current().entityText(getId().toString(), target.uuid() + ":stacks", player, target,
          List.of("x" + byLevel(getConfig().stacksByLevel, use.level())), MarkStyle.outline(HUNT), ticks);
    }
    cue(player.location(), AgilityMoves.cue(CUE_LAND, this), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> { });
    cue(target.location(), AgilityMoves.cue(CUE_MARK, this), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .burst(Particles.CRIT, 8, 0.4D)
        .sound(Sounds.ENTITY_WOLF_GROWL, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  private record Quarry(LivingRef target, long at) {
  }

  @ConfigDescription("A sprint jump landing beside your recent quarry primes your next hit on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Predator Focus stacks the pounce gives at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Bonus damage per stack.", impact = "Higher values hit harder.")
    double damagePerStack = 1D;
    @ConfigDoc(value = "Ticks a hit mob stays your quarry.", impact = "Higher values allow slower pounces.")
    long memoryTicks = 100L;
    @ConfigDoc(value = "Farthest from the quarry you can land, in blocks.", impact = "Higher values pounce from further off.")
    double landingBlocks = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 6_000L, 6_000L};
    }
  }
}
