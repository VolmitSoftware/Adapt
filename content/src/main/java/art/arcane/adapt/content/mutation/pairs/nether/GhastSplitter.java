package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Nether leading Axes, third ability: swing your axe at a ghast fireball close to you and it splits in the air,
 * bursting harmlessly short of you.
 */
public final class GhastSplitter extends PairAbility<GhastSplitter.Config> {
  private Subscription splitKey = Subscription.NONE;

  public GhastSplitter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    splitKey = BindingRoute.on(this, NetherDeclarations.Bindings.FIREBALL_SPLIT, (PlayerRef player) -> {
      if (ItemKinds.isAxe(player.inventory().mainHand())) {
        split(player);
      }
    });
  }

  @Override
  public void unregister() {
    splitKey.cancel();
    splitKey = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerAnimationEvent e) {
    PlayerRef player = e.player();
    if (!BindingRoute.vanilla(player, NetherDeclarations.Bindings.FIREBALL_SPLIT) || e.isCancelled() || e.animation() != PlayerAnimationEvent.Animation.ARM_SWING
        || !ItemKinds.isAxe(player.inventory().mainHand())) {
      return;
    }
    split(player);
  }

  private void split(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    EntityRef fireball = nearest(player, byLevel(getConfig().rangeByLevel, level));
    if (fireball != null) {
      fire(player, null, fireball.location(), false, fireball);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef fireball = context(EntityRef.class);
    if (fireball == null || !fireball.isValid()) {
      return Outcome.MISSED;
    }
    FxCue split = new FxCue(NetherDeclarations.Cues.FIREBALL_SPLIT, FxArgs.builder()
        .vector("velocity", fireball.velocity())
        .number("yaw", use.player().location().yaw())
        .build());
    cue(fireball.location(), split, FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .burst(Particles.FLAME, 16, 0.6D)
        .burst(Particles.SMOKE, 10, 0.6D)
        .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.4F, 1.6F));
    fireball.remove();
    return Outcome.INSTANT;
  }

  private static @Nullable EntityRef nearest(PlayerRef player, double range) {
    EntityRef best = null;
    double bestDistance = range * range;
    for (EntityRef nearby : player.nearbyEntities(range, range, range)) {
      double distance = nearby.location().distanceSquared(player.location());
      if (NetherKit.ghastFireball(nearby) && distance <= bestDistance) {
        best = nearby;
        bestDistance = distance;
      }
    }
    return best;
  }

  @ConfigDescription("Swinging an axe at a nearby ghast fireball splits it harmlessly in the air.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How close the fireball must be to split, in blocks, at levels 1, 2 and 3.", impact = "Higher values split fireballs further out.")
    double[] rangeByLevel = {2D, 3D, 4D};

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
