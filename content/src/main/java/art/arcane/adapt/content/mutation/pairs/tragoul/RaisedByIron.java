package art.arcane.adapt.content.mutation.pairs.tragoul;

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
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.golemancy.GolemAnimusBinding;
import art.arcane.adapt.content.adaptation.tragoul.ServantRise;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * TragOul leading Golemancy, third ability: a servant raised while you look at one of your working or posted golems a
 * few blocks off rises beside it and holds that spot. Golems following you are looked past, so a combat raise is
 * unchanged.
 */
public final class RaisedByIron extends ServantRaiseAbility<RaisedByIron.Config> {
  private static final MarkStyle TIE = new MarkStyle(new Rgb(196, 188, 170), 0.7F, 1.5F, false, false);
  private static final int TIE_TICKS = 200;

  public RaisedByIron(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
    requires(GolemAnimusBinding.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Override
  protected boolean ready(PlayerRef player) {
    return lookedGolem(player, byLevel(getConfig().reachByLevel, getActiveLevel(player))) != null;
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef servant = context(MobRef.class);
    PlayerRef player = use.player();
    if (servant == null || !servant.isValid()) {
      return Outcome.MISSED;
    }
    EntityRef golem = lookedGolem(player, byLevel(getConfig().reachByLevel, use.level()));
    if (golem == null) {
      return Outcome.MISSED;
    }
    Loc at = golem.location();
    Loc from = player.location();
    double dx = from.x() - at.x();
    double dz = from.z() - at.z();
    double length = Math.max(0.01D, Math.sqrt((dx * dx) + (dz * dz)));
    Loc beside = at.add((dx / length) * getConfig().besideBlocks, 0D, (dz / length) * getConfig().besideBlocks);
    boolean risen = ServantRise.rise(this, servant, beside, player, false);
    if (!risen) {
      servant.teleport(beside, TeleportCause.PLUGIN);
    }
    TragoulSkeletalServant pack = ServantRaises.pack();
    if (pack != null) {
      pack.order(servant, ServantOrder.hold(beside));
    }
    TragoulCues.markLine(TragOulDeclarations.MARK_CHANNEL_IRON_POST, servant.uuid().toString(), player,
        beside.add(0, 1D, 0), at.add(0, golem.height() * 0.5D, 0), TIE, TIE_TICKS);
    if (risen) {
      fx(beside.add(0, 1D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
          .sound(Sounds.ENTITY_IRON_GOLEM_STEP, 0.8F, 0.8F);
      return Outcome.INSTANT;
    }
    fx(beside.add(0, 1D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .burst(Particles.SOUL, 10, 0.4D)
        .sound(Sounds.ENTITY_IRON_GOLEM_STEP, 0.8F, 0.8F);
    return Outcome.INSTANT;
  }

  /**
   * The player's own working or posted golem their look rests on, between {@link Config#minimumDistance} and
   * {@code reach} blocks, or null.
   */
  private @Nullable EntityRef lookedGolem(PlayerRef player, double reach) {
    Loc eye = player.eyeLocation();
    double nearest = getConfig().minimumDistance * getConfig().minimumDistance;
    RayHit hit = player.world().rayTraceEntityHit(eye.position(), eye.direction(), reach, 0.6D,
        (EntityRef entity) -> owns(player, entity) && entity.location().distanceSquared(player.location()) >= nearest);
    return hit == null ? null : hit.entity();
  }

  private static boolean owns(PlayerRef player, EntityRef entity) {
    if (entity.uuid().equals(player.uuid())) {
      return false;
    }
    Optional<GolemHandle> handle = GolemancyRuntime.handle(entity);
    return handle.isPresent() && player.uuid().equals(handle.get().owner())
        && handle.get().state().mode() != GolemMode.FOLLOW;
  }

  @ConfigDescription("A servant raised while you look at one of your working or posted golems rises beside it and holds there.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest golem you can raise beside, in blocks, at levels 1, 2 and 3.", impact = "Higher values reach golems further away.")
    double[] reachByLevel = {32D, 48D, 64D};
    @ConfigDoc(value = "Blocks from the golem, toward you, the servant rises.", impact = "Higher values keep it further from the golem.")
    double besideBlocks = 1.5D;
    @ConfigDoc(value = "Closest a golem can be, in blocks, and still take the servant.", impact = "Higher values keep golems near you from taking an ordinary raise.")
    double minimumDistance = 6D;
  }
}
