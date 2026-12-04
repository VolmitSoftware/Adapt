package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Brewing, first ability: an axe thrown with a splash or lingering potion in the off hand carries it and
 * breaks it where the axe hits. One potion per throw; its own added effects last a share of their time.
 */
public final class FlaskAxe extends PairAbility<FlaskAxe.Config> {
  private static final Id SPLASH = Id.minecraft("splash_potion");
  private static final Id LINGERING = Id.minecraft("lingering_potion");
  private static final Id LEGACY_POTION = Id.minecraft("potion");
  private final Map<UUID, Flask> flasks = new ConcurrentHashMap<>();

  /** The shortened potion a throw carries and the potion taken from the off hand for it. */
  private record Flask(ItemRef carried, ItemRef taken) {
  }

  public FlaskAxe(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/flask_axe"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().durationShareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().extraCooldownMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    thrown(e.player());
  }

  private void thrown(PlayerRef player) {
    ItemRef off = player.inventory().offHand();
    if (off == null || off.isEmpty() || !(SPLASH.equals(off.type()) || LINGERING.equals(off.type()))
        || getActiveLevel(player) <= 0) {
      return;
    }
    AxesKit.Launched ball = AxesKit.justThrown(player);
    if (ball != null && !flasks.containsKey(ball.id())) {
      fire(player, null, ball.location(), false, ball);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Launched ball = context(AxesKit.Launched.class);
    PlayerRef player = use.player();
    ItemRef off = player.inventory().offHand();
    if (ball == null || off == null || off.isEmpty() || flasks.size() >= getConfig().maxTracked) {
      return Outcome.MISSED;
    }
    ItemRef taken = off.copyWithAmount(1);
    ItemRef flask = shortened(taken.copy(), byLevel(getConfig().durationShareByLevel, use.level()));
    if (off.amount() > 1) {
      off.setAmount(off.amount() - 1);
      player.inventory().setOffHand(off);
    } else {
      player.inventory().setOffHand(AdaptApi.platform().host().items().empty());
    }
    flasks.put(ball.id(), new Flask(flask, taken));
    AxesKit.whenGone(player, ball.entity(), () -> refund(player, ball.id()));
    if (ball.ball() == null) {
      AxesKit.carry(ball.entity(), flask, getConfig().strapTicks);
    }
    Id axe = ball.axeType();
    int extra = (int) (byLevel(getConfig().extraCooldownMillisByLevel, use.level()) / 50L);
    if (extra > 0) {
      player.setCooldown(axe, player.cooldownTicks(axe) + extra);
    }
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    Flask flask = flasks.remove(impact.axe());
    if (flask == null) {
      return;
    }
    if (impact.modded()) {
      AxesKit.drop(impact.entity());
    }
    shatter(impact.thrower(), impact.at().add(0D, 0.3D, 0D), flask.carried());
  }

  /** A throw that ended without an impact hands its potion back. */
  private void refund(PlayerRef player, UUID axe) {
    Flask flask = flasks.remove(axe);
    if (flask == null) {
      return;
    }
    if (!player.isOnline() || player.isDead()) {
      player.world().dropItem(player.location().position(), flask.taken());
      return;
    }
    for (ItemRef left : player.inventory().addItem(flask.taken())) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  private static void shatter(PlayerRef player, Loc at, ItemRef flask) {
    EntityRef potion = spawn(at, flask, player, flask.type());
    if (potion == null) {
      spawn(at, flask, player, LEGACY_POTION);
    }
  }

  private static EntityRef spawn(Loc at, ItemRef flask, PlayerRef player, Id type) {
    try {
      EntityRef spawned = at.world().spawn(type, at, (EntityRef entity) -> {
        if (entity instanceof ProjectileRef thrown) {
          thrown.setItem(flask.copy());
          thrown.setShooter(player);
          thrown.setVelocity(new Vec3(0D, -0.5D, 0D));
        }
      });
      if (spawned instanceof ProjectileRef) {
        return spawned;
      }
      if (spawned != null) {
        spawned.remove();
      }
      return null;
    } catch (Throwable error) {
      return null;
    }
  }

  /** A copy of {@code flask} whose own added effects last {@code share} of their time. */
  static ItemRef shortened(ItemRef flask, double share) {
    PotionContents contents = flask.potionContents().orElse(null);
    if (contents == null || contents.customEffects().isEmpty() || share >= 1D) {
      return flask;
    }
    List<EffectInstance> effects = new ArrayList<>();
    for (EffectInstance effect : contents.customEffects()) {
      effects.add(EffectInstance.of(effect.type(), Math.max(1, (int) Math.round(effect.durationTicks() * share)),
          effect.amplifier()));
    }
    ItemRef copy = flask.copy();
    copy.setPotionContents(contents.withCustomEffects(effects));
    return copy;
  }

  @Override
  protected void onRuntimeActivated() {
  }

  @Override
  public void unregister() {
    flasks.clear();
    super.unregister();
  }

  @ConfigDescription("An axe thrown with a splash or lingering potion in the off hand breaks the potion where it hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the potion's added effect time it keeps at levels 1, 2 and 3.", impact = "Higher values keep carried potions closer to full.")
    double[] durationShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Throw cooldown added by carrying a potion at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let you throw potions faster.")
    long[] extraCooldownMillisByLevel = {2_000L, 1_000L, 0L};
    @ConfigDoc(value = "Most potion throws remembered at once.", impact = "Lower values bound memory on busy servers.")
    int maxTracked = 256;
    @ConfigDoc(value = "Ticks the bottle shows strapped to a modded thrown axe.", impact = "Raise it if long throws lose the bottle in flight.")
    int strapTicks = 60;
  }
}
