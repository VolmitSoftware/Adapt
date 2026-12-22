package art.arcane.adapt.content.adaptation.nether.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherSkeletonHarvest;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.adaptation.nether.NetherSkullYeet;
import art.arcane.adapt.content.adaptation.nether.NetherWitherHarvest;
import art.arcane.adapt.content.adaptation.nether.NetherWitherResist;
import art.arcane.adapt.content.adaptation.nether.NetherWitherWard;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;

/**
 * Skull Toss, Wither Resistance and Wither Harvest fused: wither skeleton skulls are thrown as wither skulls, wither
 * damage is shrugged off with or without netherite, and wither skeletons drop more bones, coal and skulls.
 */
public class WitherKing extends SkillUpgrade<WitherKing.Config> {
  public static final Id ID = Id.adapt("nether/upgrade/wither_king");

  private static final Map<Id, BiConsumer<PlayerRef, EntityRef>> THROWN = new ConcurrentHashMap<>();

  private final NetherSkullToss toss = new NetherSkullToss(this);
  private final NetherWitherWard ward = new NetherWitherWard(this, this::fx, cooldowns());
  private final Map<UUID, Long> freeUntil = playerState();

  public WitherKing() {
    super(ID);
    toss.onLaunch((PlayerRef thrower, EntityRef skull) -> {
      for (BiConsumer<PlayerRef, EntityRef> listener : THROWN.values()) {
        listener.accept(thrower, skull);
      }
    });
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("wither_skeleton_skull"));
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, NetherSkullYeet.SNEAK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getSkullCooldownMillis(level), 0), 1);
    statLore(v, Format.pc(getShrugChance(level, 0) / 100D, 0), 2);
    statLore(v, Format.pc(getSkullChance(level), 0), 3);
  }

  @ReceiveCancelledEvents
  @Handle(ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (preferenceEnabled(p, NetherSkullYeet.SNEAK) && !p.isSneaking()) {
      return;
    }
    withAdaptedPlayer(p, () -> {
      boolean free = freeThrowHeld(p);
      if (toss.toss(e, p, getSkullCooldownMillis(getLevel(p)), getConfig().xpPerSkull, free)) {
        if (free) {
          freeUntil.remove(p.uuid());
        }
        cue(p, MutationCue.FIGHT);
      }
    });
  }

  /**
   * Calls {@code listener} after each Wither King skull launches, with the skull in flight, replacing an earlier
   * listener under {@code source}.
   */
  public static Subscription onThrown(Id source, BiConsumer<PlayerRef, EntityRef> listener) {
    THROWN.put(source, listener);
    return () -> THROWN.remove(source, listener);
  }

  /** Whether the player's skull throw cooldown has run out. */
  public boolean ready(PlayerRef p) {
    return toss.ready(p, getSkullCooldownMillis(getLevel(p)));
  }

  /** Starts the player's skull throw cooldown as if they had just thrown. */
  public void markThrown(PlayerRef p) {
    toss.markThrown(p, getSkullCooldownMillis(getLevel(p)));
  }

  /** The player's next throw before {@code untilMillis} spends no skull and ignores the cooldown. */
  public void freeThrow(PlayerRef player, long untilMillis) {
    freeUntil.put(player.uuid(), untilMillis);
  }

  private boolean freeThrowHeld(PlayerRef p) {
    Long until = freeUntil.get(p.uuid());
    if (until == null) {
      return false;
    }
    if (System.currentTimeMillis() > until) {
      freeUntil.remove(p.uuid());
      return false;
    }
    return true;
  }

  /**
   * Throws the player's skull from their eye now, honouring the cooldown and blast rules; a {@code conjured} skull costs
   * nothing, otherwise one wither skeleton skull is taken from the inventory. Null when on cooldown, not owned or out of
   * skulls.
   */
  public @Nullable EntityRef throwFrom(PlayerRef player, boolean conjured) {
    if (!isEnabled() || getActiveLevel(player) <= 0) {
      return null;
    }
    long cooldownMillis = getSkullCooldownMillis(getLevel(player));
    if (!toss.ready(player, cooldownMillis) || !conjured && !spendSkull(player)) {
      return null;
    }
    toss.markThrown(player, cooldownMillis);
    EntityRef skull = toss.throwNow(player, getConfig().xpPerSkull);
    if (skull != null) {
      cue(player, MutationCue.FIGHT);
    }
    return skull;
  }

  private boolean spendSkull(PlayerRef player) {
    if (player.gameMode() == GameMode.CREATIVE) {
      return true;
    }
    for (int slot = 0; slot < player.inventory().size(); slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && !item.isEmpty() && item.type().equals(NetherSkullToss.WITHER_SKELETON_SKULL)) {
        int found = slot;
        return payItemCost(player, "skull", AdaptApi.platform().host().items().create(NetherSkullToss.WITHER_SKELETON_SKULL),
            1, () -> {
              item.setAmount(item.amount() - 1);
              player.inventory().setItem(found, item);
              return true;
            });
      }
    }
    return false;
  }

  /** Wither King's skull look flying from {@code from} into {@code target}, with no skull and no blast. */
  public static void skullFx(Adaptation<?> owner, PlayerRef player, Loc from, LivingRef target) {
    Loc at = target.location().add(0D, target.height() * 0.5D, 0D);
    Fx.now(owner, from, FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .line(Particles.SOUL_FIRE_FLAME, at.x(), at.y(), at.z(), 12);
    Fx.cue(owner, at, new FxCue(NetherDeclarations.Cues.SKULL_IMPACT, FxArgs.builder()
            .vector("velocity", at.position().subtract(from.position()).normalize())
            .flag("block", false)
            .number("radius", 0D)
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.SOUL, 8, 0D, 0D, 0D, 0.4D, 0.04D)
        .sound(Sounds.ENTITY_WITHER_SHOOT, 0.6F, 1.2F));
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageByEntityEvent e) {
    if (NetherSkullToss.spares(this, e, getConfig().ignorePassiveMobs)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    NetherSkullToss.protectBlocks(this, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    NetherSkullToss.forget(e);
  }

  @Handle
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.WITHER || !(e.entity() instanceof PlayerRef p)) {
      return;
    }

    withActiveLevel(p, e, (int level) -> {
      double chance = getShrugChance(level, NetherWitherWard.netheritePieces(p));
      if (NetherWitherResist.winsChanceRoll(chance, ThreadLocalRandom.current().nextDouble(100D))) {
        e.setCancelled(true);
        if (ward.feedback(p, chance >= 100D)) {
          cue(p, MutationCue.BOON);
        }
      }
    });
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef p = NetherSkeletonHarvest.harvester(this, e);
    if (p == null) {
      return;
    }

    withActiveLevel(p, (int level) -> {
      NetherSkeletonHarvest.harvest(this, p, e, getBonusBones(level), getBonusCoal(level), getSkullChance(level));
      xpOn(p, e.entity(), getConfig().xpPerHarvest);
      cue(p, MutationCue.WORK);
    });
  }

  long getSkullCooldownMillis(int level) {
    return NetherSkullYeet.cooldownSeconds(getConfig().skullCooldownSecondsBase, getConfig().skullCooldownSecondsPerLevel, level)
        * 1000L;
  }

  /** Percent chance to shrug off one wither tick while wearing {@code netheritePieces} pieces of netherite. */
  double getShrugChance(int level, int netheritePieces) {
    return Math.min(100D, getConfig().shrugChanceBase + (level * getConfig().shrugChancePerLevel)
        + (netheritePieces * getConfig().shrugChancePerNetheritePiece));
  }

  public int getBonusBones(int level) {
    return NetherWitherHarvest.bonusAmount(getLevelPercent(level), getConfig().bonusBonesBase, getConfig().bonusBonesFactor);
  }

  public int getBonusCoal(int level) {
    return NetherWitherHarvest.bonusAmount(getLevelPercent(level), getConfig().bonusCoalBase, getConfig().bonusCoalFactor);
  }

  public double getSkullChance(int level) {
    return NetherWitherHarvest.skullChance(getLevelPercent(level), getConfig().skullChanceBase, getConfig().skullChanceFactor,
        getConfig().maxSkullChance);
  }

  @ConfigDescription("Throw wither skulls, shrug off wither and harvest more from wither skeletons.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Skull throw cooldown before level scaling, in seconds.", impact = "Higher values make skull throws rarer.")
    int skullCooldownSecondsBase = 12;
    @ConfigDoc(value = "Skull throw cooldown removed per level, in seconds.", impact = "Higher values let higher levels throw more often; never below 1 second.")
    int skullCooldownSecondsPerLevel = 3;
    @ConfigDoc(value = "Skill XP for each skull thrown.", impact = "Higher values reward throwing skulls.")
    double xpPerSkull = 60;
    @ConfigDoc(value = "Exclude passive and neutral mobs from skull blasts.", impact = "When enabled, thrown skulls spare passive mobs.")
    boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Percent chance to shrug off a wither tick before level scaling.", impact = "Higher values make wither harmless more often.")
    double shrugChanceBase = 40;
    @ConfigDoc(value = "Percent chance to shrug off wither added per level.", impact = "Higher values reward higher levels more.")
    double shrugChancePerLevel = 20;
    @ConfigDoc(value = "Percent chance to shrug off wither added per netherite armor piece worn.", impact = "Higher values reward wearing netherite.")
    double shrugChancePerNetheritePiece = 5;
    @ConfigDoc(value = "Bonus bones from a wither skeleton before level scaling.", impact = "Higher values drop more bones.")
    double bonusBonesBase = 2;
    @ConfigDoc(value = "Bonus bones added across the levels.", impact = "Higher values reward higher levels more.")
    double bonusBonesFactor = 3;
    @ConfigDoc(value = "Bonus coal from a wither skeleton before level scaling.", impact = "Higher values drop more coal.")
    double bonusCoalBase = 1;
    @ConfigDoc(value = "Bonus coal added across the levels.", impact = "Higher values reward higher levels more.")
    double bonusCoalFactor = 3;
    @ConfigDoc(value = "Wither skeleton skull drop chance before level scaling.", impact = "Higher values drop skulls more often.")
    double skullChanceBase = 0.08;
    @ConfigDoc(value = "Skull drop chance added across the levels.", impact = "Higher values reward higher levels more.")
    double skullChanceFactor = 0.17;
    @ConfigDoc(value = "Highest skull drop chance at any level.", impact = "Caps the skull drop chance.")
    double maxSkullChance = 0.25;
    @ConfigDoc(value = "Skill XP for each wither skeleton harvested.", impact = "Higher values reward hunting wither skeletons.")
    double xpPerHarvest = 15;
  }
}
