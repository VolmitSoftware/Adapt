package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pickaxes leading Brewing, third ability: with a pickaxe in hand and a beneficial potion you brewed running, harmful
 * effects from mobs and the world are refused, each refusal taking time from your longest-running brewed effect.
 * Effects any player applies always land.
 */
public final class PhilterSkin extends PairAbility<PhilterSkin.Config> {
  private static final Set<EntityPotionEffectEvent.Cause> REFUSABLE = EnumSet.of(EntityPotionEffectEvent.Cause.ATTACK,
      EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD, EntityPotionEffectEvent.Cause.POTION_SPLASH,
      EntityPotionEffectEvent.Cause.WITHER_ROSE, EntityPotionEffectEvent.Cause.UNKNOWN);
  /** Causes that need no known source: the rose, the warden's pulse, and a bite, as {@link #playerHits} knows players. */
  private static final Set<EntityPotionEffectEvent.Cause> SOURCELESS = EnumSet.of(EntityPotionEffectEvent.Cause.ATTACK,
      EntityPotionEffectEvent.Cause.WITHER_ROSE, EntityPotionEffectEvent.Cause.UNKNOWN);
  /** The tick each player was last hurt by a player, so an effect riding that hit is never refused. */
  private final Map<UUID, Long> playerHits = playerState();

  public PhilterSkin(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().costSecondsByLevel, level) * 1000L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef player && fromPlayer(e.damager(), player)) {
      playerHits.put(player.uuid(), AdaptApi.clock().tick());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityPotionEffectEvent e) {
    EffectInstance added = e.newEffect();
    if (e.isCancelled() || added == null || !(e.entity() instanceof PlayerRef player) || !REFUSABLE.contains(e.cause())
        || (e.action() != EntityPotionEffectEvent.Action.ADDED && e.action() != EntityPotionEffectEvent.Action.CHANGED)
        || !covered(added.type()) || !Brews.harmful(added.type()) || getActiveLevel(player) <= 0
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || longest(player) == null || byPlayer(e, player)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityPotionEffectEvent e = context(EntityPotionEffectEvent.class);
    PlayerRef player = use.player();
    EffectInstance paying = longest(player);
    if (e == null || paying == null) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    int left = paying.durationTicks() - (int) (byLevel(getConfig().costSecondsByLevel, use.level()) * 20L);
    player.removeEffect(paying.type());
    if (left > 0) {
      player.addEffect(EffectInstance.of(paying.type(), left, paying.amplifier()).withParticles(paying.particles())
          .withIcon(paying.icon()));
      Brews.holdBrew(player, paying.type(), left);
    }
    Rgb color = BrewFx.color(paying.type());
    double chest = player.height() * getConfig().chestShare;
    cue(player, new FxCue(PickaxesDeclarations.CUE_PHILTER_SKIN, FxArgs.builder().color("potion", color)
            .number("height", chest).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx
            .particle(Particles.dust(color, 0.6F), getConfig().fallbackMotes, 0D, chest, 0D, 0.45D, 0D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.5F));
    return Outcome.QUIET;
  }

  private boolean covered(Id type) {
    for (String name : getConfig().coveredEffects) {
      if (type.equals(Id.parse(name))) {
        return true;
      }
    }
    return false;
  }

  /**
   * Whether a player stands anywhere behind the effect: the source itself, a projectile's shooter, a player's pet, the
   * brewer of a cloud, or a player hit on this tick. An unknown source counts as a player except for an attack, a
   * rose or an unknown cause.
   */
  private boolean byPlayer(EntityPotionEffectEvent e, PlayerRef player) {
    Long hit = playerHits.get(player.uuid());
    if (e.cause() == EntityPotionEffectEvent.Cause.ATTACK && hit != null && hit == AdaptApi.clock().tick()) {
      return true;
    }
    EntityRef source = e.source();
    if (source == null) {
      return !SOURCELESS.contains(e.cause());
    }
    return fromPlayer(source, player) || source.uuid().equals(player.uuid()) || Brews.cloudBrewer(source) != null;
  }

  /** The source is a player, a player's projectile or a player's pet. */
  private static boolean fromPlayer(@Nullable EntityRef source, PlayerRef player) {
    EntityRef origin = source instanceof ProjectileRef projectile ? projectile.shooter() : source;
    if (origin == null) {
      return source instanceof ProjectileRef projectile && projectile.shooterId() != null;
    }
    return origin instanceof PlayerRef || origin.tameOwner() != null;
  }

  /** The beneficial brewed effect with the most time left, or null when none runs. */
  private static @Nullable EffectInstance longest(PlayerRef player) {
    EffectInstance best = null;
    for (EffectInstance effect : Brews.runningBrews(player)) {
      if (!effect.isInfinite() && Brews.beneficial(effect.type())
          && (best == null || effect.durationTicks() > best.durationTicks())) {
        best = effect;
      }
    }
    return best;
  }

  @ConfigDescription("With a pickaxe in hand and a beneficial brew of yours running, harmful effects from mobs and the world are refused at the cost of potion time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds taken from the longest brewed effect per refusal at levels 1, 2 and 3.", impact = "Lower values let one potion refuse more.")
    long[] costSecondsByLevel = {20L, 15L, 10L};
    @ConfigDoc(value = "Harmful effects that can be refused.", impact = "Adding an effect here lets the skin refuse it too.")
    String[] coveredEffects = {"minecraft:poison", "minecraft:mining_fatigue", "minecraft:darkness", "minecraft:wither",
        "minecraft:slowness", "minecraft:weakness", "minecraft:hunger", "minecraft:blindness", "minecraft:nausea"};
    @ConfigDoc(value = "Share of your height where the refusal ring sits.", impact = "Higher values lift the ring toward the head.")
    double chestShare = 0.7D;
    @ConfigDoc(value = "Brew motes the plain fallback rings round the chest.", impact = "Higher values show a fuller ring without the client mod.")
    int fallbackMotes = 8;
  }
}
