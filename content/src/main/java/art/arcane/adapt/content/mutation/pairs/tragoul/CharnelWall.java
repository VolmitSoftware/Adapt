package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * TragOul leading Blocking, second ability: every hostile mob pressed against your standing Living Wall is drained into
 * you each second, and a mob that dies against the wall bursts in a wider nova.
 */
public final class CharnelWall extends PairAbility<CharnelWall.Config> {
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id SCULK_SPREAD = Id.minecraft("block.sculk.spread");
  private static final Rgb BLOOD = new Rgb(130, 0, 10);

  public CharnelWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    requires(LivingWall.ID, CrimsonTide.ID, PlagueNova.ID);
    setInterval(1_000L);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainPerSecondByLevel, level), 1), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef player = profile.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  /** Drains what presses on the player's wall, up to the target cap, nearest first. */
  void pulse(PlayerRef player) {
    LivingWall.Span wall = span(player);
    if (wall == null || !player.isOnline()) {
      return;
    }
    List<LivingRef> pressed = pressed(player, wall);
    if (!pressed.isEmpty()) {
      fire(player, null, wall.center(), false, new Pressed(wall, pressed));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Pressed pressed = context(Pressed.class);
    PlayerRef player = use.player();
    if (pressed == null || pressed.targets().isEmpty()) {
      return Outcome.MISSED;
    }
    double damage = byLevel(getConfig().drainPerSecondByLevel, use.level()) * getConfig().pulseSeconds;
    Loc center = pressed.wall().center();
    wallCue(player, pressed.wall());
    for (LivingRef target : pressed.targets()) {
      drain(player, target, damage, center);
    }
    return Outcome.QUIET;
  }

  /** A mob the owner kills against the wall bursts in the owner's nova, wider by a share of its radius. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef corpse = e.entity();
    if (killer == null || corpse instanceof PlayerRef || getActiveLevel(killer) <= 0) {
      return;
    }
    LivingWall.Span wall = span(killer);
    if (wall == null || !nearWall(wall, corpse.location(), getConfig().deathReach)) {
      return;
    }
    PlagueNova plague = PairAbility.owned(PlagueNova.ID, PlagueNova.class);
    if (plague == null || !plague.isEnabled() || plague.getActiveLevel(killer) <= 0) {
      return;
    }
    NovaBursts.scale(corpse, 1D, plague.getNovaRadius(plague.getActiveLevel(killer)) * getConfig().novaRadiusBonus);
  }

  private @Nullable LivingWall.Span span(PlayerRef player) {
    LivingWall wall = PairAbility.owned(LivingWall.ID, LivingWall.class);
    return wall == null || !wall.isEnabled() || getActiveLevel(player) <= 0 ? null : wall.span(player.uuid());
  }

  private List<LivingRef> pressed(PlayerRef player, LivingWall.Span wall) {
    double reach = Math.max(wall.width() / 2D + 2D, getConfig().frontReach + 1D);
    List<LivingRef> found = new ArrayList<>();
    Set<UUID> seen = new HashSet<>();
    for (EntityRef entity : player.world().nearbyEntities(wall.center().position(), reach, reach, reach)) {
      if (entity instanceof LivingRef target && !(target instanceof PlayerRef) && !target.isDead()
          && (target.has(EntityTrait.ENEMY) || target.has(EntityTrait.MONSTER)) && seen.add(target.uuid())
          && nearWall(wall, target.location(), getConfig().frontReach) && canDamageTarget(player, target)) {
        found.add(target);
      }
    }
    Vec3 at = wall.center().position();
    found.sort(Comparator.comparingDouble((LivingRef target) -> target.location().position().subtract(at).lengthSquared()));
    return found.size() > getConfig().maxTargets ? new ArrayList<>(found.subList(0, getConfig().maxTargets)) : found;
  }

  /**
   * Whether {@code at} touches the wall or stands within {@code reach} blocks in front of one of its cells. The wall
   * faces the way its owner looked, so the front is the side the horde comes from.
   */
  static boolean nearWall(LivingWall.Span wall, Loc at, double reach) {
    double fx = wall.facing().x();
    double fz = wall.facing().z();
    double length = Math.sqrt(fx * fx + fz * fz);
    if (length < 1.0E-6D) {
      return false;
    }
    fx /= length;
    fz /= length;
    for (BlockRef cell : wall.blocks()) {
      double dx = at.x() - (cell.x() + 0.5D);
      double dz = at.z() - (cell.z() + 0.5D);
      double forward = dx * fx + dz * fz;
      double side = Math.abs(-dx * fz + dz * fx);
      if (forward >= -0.5D && forward <= reach && side <= 0.8D && at.y() >= cell.y() - 1.5D && at.y() <= cell.y() + 1.5D) {
        return true;
      }
    }
    return false;
  }

  private void drain(PlayerRef player, LivingRef target, double damage, Loc wallAt) {
    boolean farmed = Mutations.farmed(player, target);
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead() || !canDamageTarget(player, target)) {
        return;
      }
      double before = target.health();
      PeriodicDamage.pulse(target, () -> AbilityDamage.dealAs(target, damage, MAGIC, player));
      double lost = Math.max(0D, before - (target.isDead() ? 0D : target.health()));
      streak(player, target, wallAt);
      AdaptApi.scheduler().runEntity(player, () -> feed(player, lost, farmed));
    });
  }

  private void feed(PlayerRef player, double lost, boolean farmed) {
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    if (tide != null && lost > 0D && player.isOnline() && !player.isDead()) {
      tide.siphon(player, lost, farmed);
    }
  }

  private void wallCue(PlayerRef player, LivingWall.Span wall) {
    Loc base = wall.center();
    int low = Integer.MAX_VALUE;
    int high = Integer.MIN_VALUE;
    for (BlockRef cell : wall.blocks()) {
      low = Math.min(low, cell.y());
      high = Math.max(high, cell.y());
    }
    FxArgs args = FxArgs.builder().integer("phase", 0).integer("width", wall.width()).integer("height", Math.max(1, high - low + 1))
        .number("fx", wall.facing().x()).number("fz", wall.facing().z()).build();
    TragoulCues.play(this, base, TragOulDeclarations.CUE_CHARNEL_WALL, args, FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.dustBurst(BLOOD, 6, 0.6D, 1F).sound(SCULK_SPREAD, 0.4F, 0.9F));
  }

  private void streak(PlayerRef player, LivingRef target, Loc wallAt) {
    Loc from = target.location().add(0D, target.height() * 0.6D, 0D);
    Loc chest = player.location().add(0D, 1.1D, 0D);
    FxArgs args = TragoulCues.toward(from, wallAt.add(0D, 1D, 0D)).integer("phase", 1)
        .number("px", chest.x() - from.x()).number("py", chest.y() - from.y()).number("pz", chest.z() - from.z()).build();
    TragoulCues.play(this, from, TragOulDeclarations.CUE_CHARNEL_WALL, args, FxPriority.TRAIL, player,
        (FxEmitter fx) -> fx.dustBurst(BLOOD, 3, 0.2D, 1F));
  }

  private record Pressed(LivingWall.Span wall, List<LivingRef> targets) {
  }

  @ConfigDescription("Hostile mobs pressed against your Living Wall are drained into you, and mobs that die there burst wider.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health drained each second from every mob against the wall, at levels 1, 2 and 3.", impact = "Higher values drain and heal faster.")
    double[] drainPerSecondByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Most mobs drained at once.", impact = "Higher values drain bigger crowds.")
    int maxTargets = 8;
    @ConfigDoc(value = "Seconds between drain pulses; each pulse drains the per-second amount times this.", impact = "Higher values drain in larger, rarer steps.")
    double pulseSeconds = 1D;
    @ConfigDoc(value = "Blocks in front of the wall's face a mob still counts as against it.", impact = "Higher values drain mobs standing further back.")
    double frontReach = 1.5D;
    @ConfigDoc(value = "Blocks in front of the wall within which a mob you kill gets the wider nova.", impact = "Higher values widen the nova for kills further from the wall.")
    double deathReach = 2D;
    @ConfigDoc(value = "Share of Plague Nova's radius added to the burst of a mob that dies against the wall.", impact = "Higher values make the burst reach further.")
    double novaRadiusBonus = 0.5D;
  }
}
