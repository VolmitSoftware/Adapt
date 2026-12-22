package art.arcane.adapt.content.mutation.pairs.axes;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Axes leading Enchanting, second ability: hit with an axe in hand and no Bark Hide left, the player's experience grows
 * a fresh layer of bark. The layer holds while the player keeps swinging and is gone on death or logout.
 */
public final class Spellbark extends PairAbility<Spellbark.Config> {
  /** Players carrying bark this ability grew, until their last axe hit's hold runs out. */
  private final Map<UUID, Boolean> grown = playerState();

  public Spellbark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
    requires(AxeBarkHide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().pointsByLevel, level), 1);
    statLore(v, Format.duration(cooldownMillis(level), 1), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef swinger && !swinger.uuid().equals(e.entity().uuid())) {
      held(swinger, e);
    }
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || getActiveLevel(player) <= 0
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand()) || !fromOther(player, e.damager())
        || AxesKit.barkStacks(player) > 0 || AxesKit.barkCap(player) <= 0) {
      return;
    }
    fire(player, e.damager(), player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    int points = byLevel(getConfig().pointsByLevel, level);
    if (room(player, level) <= 0 || !ArcaneEdge.spend(player, points, ArcaneEdge.reserveLevels(this, player))) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    if (!AdaptApi.scheduler().runEntity(player, () -> grow(player, level), 1L)) {
      grow(player, level);
    }
    return Outcome.QUIET;
  }

  /** Grows the layer a tick after the hit, so the hit that called it is never the one it absorbs. */
  private void grow(PlayerRef player, int level) {
    if (!player.isOnline() || player.isDead() || player.health() <= 0D) {
      return;
    }
    int room = room(player, level);
    if (room <= 0 || AxesKit.addBark(player, room, holdTicks()) <= 0) {
      return;
    }
    grown.put(player.uuid(), Boolean.TRUE);
    addStat(player, "axes.spellbark.layers", 1);
    cue(player, new FxCue(AxesDeclarations.CUE_SPELLBARK, FxArgs.builder().number("height", player.height()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .ring(Particles.dust(SkillMaterial.AXES_BARK, 0.7F), 0.45D, 10, 0.4D)
            .ring(Particles.dust(SkillMaterial.AXES_BARK, 0.7F), 0.45D, 10, 1.1D)
            .particle(Particles.ENCHANT, 8, 0D, 1.0D, 0D, 0.4D, 0.3D)
            .chord(Sounds.BLOCK_WOOD_PLACE, 0.5F, 0.7F, Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.35F, 1.3F));
  }

  /** An axe hit by a player carrying grown bark holds the bark for another hold window, its absorption unchanged. */
  private void held(PlayerRef player, EntityDamageByEntityEvent e) {
    if (!grown.containsKey(player.uuid()) || e.cause() != DamageCause.ENTITY_ATTACK
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand())) {
      return;
    }
    int stacks = AxesKit.barkStacks(player);
    if (stacks <= 0) {
      grown.remove(player.uuid());
      return;
    }
    double absorption = player.absorption();
    AxesKit.spendBark(player, stacks);
    AxesKit.addBark(player, stacks, holdTicks());
    player.setAbsorption(absorption);
  }

  /** Hits from another creature or another's projectile; never armor stands or the player's own. */
  private static boolean fromOther(PlayerRef player, EntityRef damager) {
    if (damager == null || damager.uuid().equals(player.uuid())) {
      return false;
    }
    if (damager instanceof ProjectileRef projectile) {
      return !player.uuid().equals(projectile.shooterId());
    }
    return damager instanceof LivingRef living && !living.has(EntityTrait.ARMOR_STAND);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    strip(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    strip(e.player());
  }

  /** Takes away the bark this ability grew with its absorption. */
  private void strip(PlayerRef player) {
    if (grown.remove(player.uuid()) != null) {
      AxesKit.spendBark(player, AxesKit.barkStacks(player));
    }
  }

  /** Stacks a layer may add now: one, inside this ability's cap and Bark Hide's own. */
  private int room(PlayerRef player, int level) {
    return Math.min(1, Math.min(AxesKit.barkCap(player), byLevel(getConfig().capByLevel, level))
        - AxesKit.barkStacks(player));
  }

  private int holdTicks() {
    return (int) Math.max(1L, getConfig().holdMillis / 50L);
  }

  @Override
  public void unregister() {
    grown.clear();
    super.unregister();
  }

  @ConfigDescription("When your bark is gone and you are hit with an axe in hand, experience grows a fresh layer of bark.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience points a layer costs at levels 1, 2 and 3.", impact = "Lower values make the shield cheaper to keep up.")
    int[] pointsByLevel = {8, 6, 5};
    @ConfigDoc(value = "Most Bark Hide stacks this ability lets you carry at levels 1, 2 and 3, never past Bark Hide's own cap.", impact = "Higher values allow a thicker shield.")
    int[] capByLevel = {3, 4, 5};
    @ConfigDoc(value = "How long a grown layer holds after your last axe hit, in milliseconds.", impact = "Higher values keep the bark between swings.")
    long holdMillis = 8_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 2_500L, 2_000L};
    }
  }
}
