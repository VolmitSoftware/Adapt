package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Nether leading Enchanting, second ability: sneak and swap hands with an enchanted weapon to burn levels of
 * experience. For a few seconds the weapon, or arrows from the bow, hit harder by the weapon's enchantment levels and
 * every hit sears. Nothing is written to the item.
 */
public final class KindledBlade extends PairAbility<KindledBlade.Config> {
  private static final DataKey<Integer> KINDLED = DataKey.adapt("nether-enchanting-kindled", DataCodecs.INT);
  private static final Id FIRECHARGE = Id.minecraft("item.firecharge.use");
  private final Map<UUID, Burst> bursts = playerState();

  public KindledBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().durationMillisByLevel, level), 0), 1);
    statLore(v, "+" + byLevel(getConfig().bonusCapByLevel, level), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
    statLore(v, Format.pc(getConfig().pvpMultiplier, 0), 4);
  }

  /** Sneak with swap-hands and an enchanted weapon starts the burst; any other swap is left alone. */
  @Handle(priority = EventPriority.HIGH)
  public void swap(PlayerSwapHandItemsEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || getActiveLevel(p) <= 0 || !p.isSneaking() || p.level() < getConfig().levelCost
        || total(p.inventory().mainHand()) <= 0 || !weapon(p.inventory().mainHand()) || !readyToFire(p)) {
      return;
    }
    e.setCancelled(true);
    fire(p, null, p.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    if (p.level() < c.levelCost) {
      return Outcome.MISSED;
    }
    p.giveExpLevels(-c.levelCost);
    long millis = byLevel(c.durationMillisByLevel, use.level());
    bursts.put(p.uuid(), new Burst(AdaptApi.clock().millis() + millis, byLevel(c.bonusCapByLevel, use.level())));
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    cue(p, new FxCue(NetherDeclarations.Cues.KINDLED_BLADE, FxArgs.builder().integer("ticks", (int) (millis / 50L)).build()),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, p, (FxEmitter fallback) -> fallback
            .burst(Particles.FLAME, 12, 0.5D)
            .chord(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.6F, 1.2F, FIRECHARGE, 0.5F, 1.1F));
    return Outcome.QUIET;
  }

  /** A bow shot while the burst runs carries the bonus the bow had when it was loosed. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef projectile = e.projectile();
    if (e.isCancelled() || !(projectile.shooter() instanceof PlayerRef shooter)) {
      return;
    }
    Burst burst = live(shooter);
    ItemRef bow = shooter.inventory().mainHand();
    if (burst != null && getActiveLevel(shooter) > 0 && ItemKinds.isRanged(bow) && total(bow) > 0) {
      projectile.data().set(KINDLED, (int) Math.min(burst.cap, total(bow)));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.MeleeContext melee = resolveMeleeContext(e, KindledBlade::weapon);
    if (melee != null) {
      Burst burst = live(melee.attacker());
      if (burst != null && total(melee.mainHand()) > 0) {
        strike(e, melee.attacker(), melee.target(), Math.min(burst.cap, total(melee.mainHand())), burst);
      }
      return;
    }
    Adaptation.ProjectileContext shot = resolveProjectileContext(e, (ProjectileRef p) -> p.data().has(KINDLED));
    Burst burst = shot == null ? null : live(shot.attacker());
    if (burst != null) {
      strike(e, shot.attacker(), shot.target(), shot.projectile().data().getOrDefault(KINDLED, 0), burst);
    }
  }

  private void strike(EntityDamageByEntityEvent e, PlayerRef player, LivingRef target, double bonus, Burst burst) {
    Config c = getConfig();
    boolean isPlayer = target instanceof PlayerRef;
    e.setDamage(e.damage() + (isPlayer ? bonus * c.pvpMultiplier : bonus));
    NetherBurn.sear(this, target, isPlayer ? c.playerSearDps : c.searDps, c.searTicks, player);
    cue(target, new FxCue(NetherDeclarations.Cues.KINDLED_BLADE, FxArgs.builder().flag("hit", true).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.FLAME, 5, 0D, target.height() * 0.5D, 0D, 0.3D, 0.02D));
  }

  private @Nullable Burst live(PlayerRef player) {
    Burst burst = bursts.get(player.uuid());
    if (burst == null) {
      return null;
    }
    if (burst.until < AdaptApi.clock().millis()) {
      bursts.remove(player.uuid(), burst);
      return null;
    }
    return burst;
  }

  /** The sum of every enchantment level on the item. */
  static int total(@Nullable ItemRef item) {
    int total = 0;
    if (item != null && !item.isEmpty()) {
      for (int level : item.enchantments().values()) {
        total += level;
      }
    }
    return total;
  }

  static boolean weapon(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && (ItemKinds.isSword(item) || ItemKinds.isAxe(item)
        || ItemKinds.isTrident(item) || ItemKinds.isMace(item) || ItemKinds.isSpear(item) || ItemKinds.isRanged(item));
  }

  private record Burst(long until, double cap) {
  }

  @ConfigDescription("Sneak and swap hands with an enchanted weapon to burn experience levels for a burst of extra damage and sear.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience levels the burst costs.", impact = "Higher values make each burst dearer.")
    int levelCost = 3;
    @ConfigDoc(value = "How long the burst lasts, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values keep the weapon ablaze longer.")
    long[] durationMillisByLevel = {6000L, 7000L, 8000L};
    @ConfigDoc(value = "Most extra damage per hit, at levels 1, 2 and 3; the extra damage is the weapon's total enchantment levels up to this.", impact = "Higher values raise the spike on heavily enchanted gear.")
    double[] bonusCapByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Share of the extra damage and sear that lands on players.", impact = "Higher values make the burst stronger in PvP.")
    double pvpMultiplier = 0.5D;
    @ConfigDoc(value = "Sear damage per second on mobs for each burst hit.", impact = "Higher values burn faster.")
    double searDps = 2D;
    @ConfigDoc(value = "Sear damage per second on players for each burst hit.", impact = "Higher values make the sear stronger in PvP.")
    double playerSearDps = 1D;
    @ConfigDoc(value = "Sear time of each burst hit, in ticks.", impact = "Higher values burn longer.")
    int searTicks = 60;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
