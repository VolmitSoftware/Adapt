package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Rift, third ability: a Feather Falling book clicked onto ender pearls makes them land you
 * without damage, and a Punch book makes them knock back the mobs where you land.
 */
public final class InkedPearls extends PairAbility<InkedPearls.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final Id FEATHER_FALLING = Id.minecraft("feather_falling");
  private static final Id PUNCH = Id.minecraft("punch");
  private static final String FEATHER = "feather";
  private static final String KNOCK = "punch";
  private static final DataKey<String> INK = DataKey.adapt("enchanting-inked-pearl", DataCodecs.STRING);

  private final Map<UUID, Long> softLanding = new ConcurrentHashMap<>();

  public InkedPearls(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().pearlsPerBookByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !EnchantingPairKit.isBookClick(e) || !ENDER_PEARL.equals(e.currentItem().type())
        || ink(e.cursor()) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    ProjectileRef pearl = e.projectile();
    ItemRef item = pearl.item();
    if (!ENDER_PEARL.equals(pearl.type()) || item == null || !item.data().has(INK)
        || !(pearl.shooter() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, pearl.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryClickEvent click = context(InventoryClickEvent.class);
    if (click != null) {
      return inscribe(use, click);
    }
    ProjectileHitEvent hit = context(ProjectileHitEvent.class);
    return hit == null ? Outcome.MISSED : land(use, hit.projectile());
  }

  private Outcome inscribe(BlockUse use, InventoryClickEvent e) {
    ItemRef pearls = e.currentItem();
    String ink = ink(e.cursor());
    if (ink == null || pearls.amount() > byLevel(getConfig().pearlsPerBookByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef inked = pearls.copy();
    inked.data().set(INK, ink);
    inked.setGlintOverride(true);
    e.setCancelled(true);
    e.setCurrentItem(inked);
    e.setCursor(AdaptApi.platform().host().items().empty());
    EnchantingCues.play(this, use.player().eyeLocation(), EnchantingDeclarations.CUE_PEARL_INK, EnchantingCues.facing(use.player()), FxPriority.TRANSITION, use.player(),
        (FxEmitter fx) -> fx
            .particle(Particles.PORTAL, 10, 0, 0, 0, 0.4D, 0.1D)
            .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.8F, 1.1F));
    return Outcome.INSTANT;
  }

  private Outcome land(BlockUse use, ProjectileRef pearl) {
    String ink = pearl.item().data().get(INK);
    PlayerRef player = use.player();
    Loc at = pearl.location();
    if (FEATHER.equals(ink)) {
      softLanding.put(player.uuid(), System.currentTimeMillis() + getConfig().landingWindowMillis);
      return Outcome.INSTANT;
    }
    if (!KNOCK.equals(ink)) {
      return Outcome.MISSED;
    }
    double r = getConfig().knockRadius;
    boolean knocked = false;
    for (EntityRef near : at.world().nearbyEntities(at.position(), r, r, r)) {
      if (!(near instanceof LivingRef mob) || near instanceof PlayerRef || !canDamageTarget(player, mob)) {
        continue;
      }
      Vec3 away = mob.location().position().subtract(at.position()).withY(0D);
      if (away.lengthSquared() < 1.0E-6D) {
        continue;
      }
      mob.setVelocity(away.normalize().multiply(getConfig().knockSpeed).withY(0.35D));
      knocked = true;
    }
    if (knocked) {
      ShockPort shocks = ShockPort.current();
      if (!shocks.available() || !shocks.shock(at, new ShockSpec(r, getConfig().knockSpeed, 4, player))) {
        fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, player).particle(Particles.GUST, 1, 0, 0.5D, 0, 0, 0);
      }
    }
    return knocked ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** An inked pearl in flight carries a glyph trail in its ink's colour. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    String ink = pearl.item() == null ? null : pearl.item().data().get(INK);
    if (ink != null && pearl.shooter() instanceof PlayerRef player) {
      Fx.attach(this, pearl, new FxCue(EnchantingDeclarations.CUE_GLYPH_TRAIL,
          FxArgs.builder().text("ink", ink).build()), FxKind.AESTHETIC, player);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!ENDER_PEARL.equals(e.damageType()) || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Long until = softLanding.remove(player.uuid());
    if (until != null && until >= System.currentTimeMillis()) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    softLanding.remove(e.player().uuid());
  }

  private static @Nullable String ink(ItemRef book) {
    if (book.storedEnchantments().containsKey(FEATHER_FALLING)) {
      return FEATHER;
    }
    return book.storedEnchantments().containsKey(PUNCH) ? KNOCK : null;
  }

  @ConfigDescription("Feather Falling or Punch books clicked onto ender pearls change how they land.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pearls one book covers at levels 1, 2 and 3.", impact = "Higher values ink bigger stacks.")
    int[] pearlsPerBookByLevel = {4, 8, 16};
    @ConfigDoc(value = "Milliseconds after an inked pearl lands in which its landing damage is taken away.", impact = "Higher values forgive slower landings.")
    long landingWindowMillis = 1_000L;
    @ConfigDoc(value = "Blocks around a Punch pearl's landing that mobs are knocked back from.", impact = "Higher values push a wider ring.")
    double knockRadius = 3D;
    @ConfigDoc(value = "Speed mobs are knocked back at.", impact = "Higher values push mobs farther.")
    double knockSpeed = 1D;
  }
}
