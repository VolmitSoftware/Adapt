package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CarriedSupply;
import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Crafting, third ability: wind charges you craft yourself are overbuilt. Their burst throws you
 * higher and hurts what it catches, and throwing the last one of a stack crafts four more from a breeze rod you carry.
 */
public final class OverbuiltCharges extends PairAbility<OverbuiltCharges.Config> {
  static final Id CUE = Id.adapt("kinetics/overbuilt_charge");
  static final DataKey<UUID> OVERBUILT_BY = DataKey.adapt("kinetics_overbuilt_by", DataCodecs.UUID_STRING);
  private static final DataKey<String> LORE_KEY = DataKey.adapt("kinetics-overbuilt-lore", DataCodecs.STRING);
  private static final Id WIND_CHARGE = Id.minecraft("wind_charge");
  private static final Id BREEZE_ROD = Id.minecraft("breeze_rod");
  private static final Id STAMP_SOURCE = Id.adapt("kinetics/overbuilt_charges");
  private static final Rgb GREY = new Rgb(150, 154, 160);
  private static final long THROW_WINDOW_MILLIS = 500L;
  private static final int OFF_HAND = -1;
  private final Map<UUID, Throw> throwing = playerState();
  private final Map<UUID, UUID> flying = new ConcurrentHashMap<>();

  public OverbuiltCharges(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wind_charge"));
    needs(PlatformNeed.item("wind_charge"));
  }

  @Override
  protected void onRuntimeActivated() {
    CraftingStations.contributeResult(STAMP_SOURCE, this::stamped);
  }

  @Override
  public void unregister() {
    CraftingStations.contributeResult(STAMP_SOURCE, (PlayerRef player, ItemRef result) -> result);
    flying.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().launchByLevel, level), 1) + " (" + Format.f(vanillaApex()
        * byLevel(getConfig().launchByLevel, level), 0) + " blocks)", 1);
    statLore(v, Format.f(byLevel(getConfig().burstDamageByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().chargesPerRod, 0), 3);
  }

  /** The height of a plain wind charge launch, in blocks, the level's multiplier scales. */
  private double vanillaApex() {
    return getConfig().vanillaLaunchBlocks;
  }

  /** Marks a crafting table result before it is taken, so a shift click batch carries the mark on every charge. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (isUnstamped(result, e.player())) {
      e.setResult(stamped(e.player(), result));
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(CraftItemEvent e) {
    ItemRef result = e.currentItem();
    if (isUnstamped(result, e.player())) {
      e.setCurrentItem(stamped(e.player(), result));
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (!e.action().isRightClick() || getActiveLevel(p) <= 0) {
      return;
    }
    ItemRef held = p.inventory().hand(e.hand());
    if (ownCharge(held, p)) {
      int slot = e.hand() == Hand.MAIN_HAND ? p.inventory().heldSlot() : OFF_HAND;
      throwing.put(p.uuid(), new Throw(System.currentTimeMillis() + THROW_WINDOW_MILLIS, slot));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef charge = e.projectile();
    if (e.isCancelled() || !WIND_CHARGE.equals(charge.type()) || !(charge.shooter() instanceof PlayerRef p)) {
      return;
    }
    Throw thrown = throwing.remove(p.uuid());
    if (thrown == null || thrown.until() < System.currentTimeMillis() || getActiveLevel(p) <= 0) {
      return;
    }
    flying.put(charge.uuid(), p.uuid());
    AdaptApi.scheduler().runEntity(p, () -> restock(p, thrown.slot()), 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    ProjectileRef charge = e.projectile();
    UUID owner = flying.remove(charge.uuid());
    if (owner == null || !(charge.shooter() instanceof PlayerRef p) || !p.uuid().equals(owner) || !p.isOnline()
        || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, null, charge.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    flying.remove(e.entity().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Loc at = use.center();
    int level = use.level();
    Config c = getConfig();
    double damage = byLevel(c.burstDamageByLevel, level);
    for (LivingRef foe : KineticsKit.foes(this, p, at, c.burstRadius, KineticsKit.MAX_CREATURES)) {
      AbilityDamage.deal(foe, damage, p);
    }
    boolean lifted = within(p, at, c.selfRadius);
    if (lifted) {
      double factor = Math.sqrt(byLevel(c.launchByLevel, level));
      AdaptApi.scheduler().runEntity(p, () -> boost(p, factor), 1L);
    }
    burst(p, at, 0);
    return Outcome.QUIET;
  }

  /** Scales the upward speed the burst just gave, leaving the sideways speed alone. */
  private void boost(PlayerRef p, double factor) {
    Vec3 velocity = p.velocity();
    if (p.isOnline() && velocity.y() > getConfig().minLaunchSpeed) {
      p.setVelocity(velocity.withY(velocity.y() * factor));
    }
  }

  private static boolean within(PlayerRef p, Loc at, double radius) {
    if (!p.location().sameWorld(at)) {
      return false;
    }
    Vec3 centre = p.location().position().add(0D, p.height() * 0.5D, 0D);
    return centre.subtract(at.position()).length() <= radius;
  }

  /** When the thrown stack is gone, one breeze rod from the inventory or a backpack becomes a fresh stack in its slot. */
  private void restock(PlayerRef p, int slot) {
    if (!p.isOnline() || getActiveLevel(p) <= 0 || !slotEmpty(p, slot)) {
      return;
    }
    Config c = getConfig();
    if (CarriedSupply.take(p, (ItemRef item) -> BREEZE_ROD.equals(item.type()), c.rodsPerRestock) < c.rodsPerRestock) {
      return;
    }
    ItemRef made = AdaptApi.platform().host().items().create(WIND_CHARGE, c.chargesPerRod);
    ItemRef stack = stamped(p, made);
    if (slot == OFF_HAND) {
      p.inventory().setOffHand(stack);
    } else {
      p.inventory().setItem(slot, stack);
    }
    burst(p, p.location().add(0D, p.height() * 0.6D, 0D), 1);
  }

  private static boolean slotEmpty(PlayerRef p, int slot) {
    ItemRef item = slot == OFF_HAND ? p.inventory().offHand() : p.inventory().item(slot);
    return item == null || item.isEmpty();
  }

  private boolean ownCharge(@Nullable ItemRef item, PlayerRef p) {
    return item != null && !item.isEmpty() && WIND_CHARGE.equals(item.type()) && p.uuid().equals(item.data().get(OVERBUILT_BY));
  }

  private boolean isUnstamped(@Nullable ItemRef result, PlayerRef p) {
    return result != null && !result.isEmpty() && WIND_CHARGE.equals(result.type()) && getActiveLevel(p) > 0
        && !p.uuid().equals(result.data().get(OVERBUILT_BY));
  }

  /** {@code result} marked as {@code p}'s own overbuilt charges when it is wind charges and they hold the ability. */
  private ItemRef stamped(PlayerRef p, ItemRef result) {
    if (!isUnstamped(result, p)) {
      return result;
    }
    ItemRef marked = result.copy();
    marked.data().set(OVERBUILT_BY, p.uuid());
    SwordBladeLore.replace(marked, LORE_KEY, null,
        TextFormat.GRAY + Text.key(PairMessages.signatureKey(getSlot()) + ".mark").resolve());
    return marked;
  }

  /** The burst: phase 0 at the charge, phase 1 at the hand that was restocked. */
  private void burst(PlayerRef p, Loc at, int phase) {
    double radius = getConfig().burstRadius;
    cue(at, new FxCue(CUE, KineticsKit.args(this).integer("phase", phase).number("radius", radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          if (phase == 0) {
            fx.ring(Particles.dust(SkillMaterial.CRAFTING_COLD_IRON, 0.8F), radius * 0.8D, 14, 0.1D)
                .ring(Particles.dust(GREY, 0.7F), radius, 18, 0.15D)
                .sound(Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.8F, 0.9F)
                .sound(Sounds.BLOCK_ANVIL_LAND, 0.2F, 1.8F);
          } else {
            fx.particle(Particles.dust(SkillMaterial.CRAFTING_COLD_IRON, 0.6F), 6, 0D, 0.1D, 0D, 0.3D, 0D)
                .sound(Id.minecraft("block.crafter.craft"), 0.5F, 1.2F);
          }
        });
    if (phase == 0) {
      PackScene ring = PackScene.open(this, at, 48D, 12, FxKind.AESTHETIC, p, 0.4D);
      if (ring != null) {
        double size = radius * 2D / 3D;
        ring.part(PackLook.GUST_RING, SkillMaterial.CRAFTING_COLD_IRON, Vec3.ZERO, new Vec3(size, size, size),
            Quat.IDENTITY, 0D);
        ring.show();
        ring.later(6, () -> ring.end(5, 1D));
      }
    }
  }

  /** The hand and slot of a throw about to launch, and when the window to launch it closes. */
  private record Throw(long until, int slot) {
  }

  @ConfigDescription("Wind charges you craft launch you higher with their burst, hurt what they catch, and restock themselves from a breeze rod when the last one is thrown.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much higher the burst throws you than a plain wind charge, at levels 1, 2 and 3.", impact = "Higher values give taller smashes from one charge.")
    double[] launchByLevel = {1.4D, 1.7D, 2D};
    @ConfigDoc(value = "Damage to creatures caught in the burst at levels 1, 2 and 3, on top of the usual knockback.", impact = "Higher values make the burst hit harder.")
    double[] burstDamageByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How high a plain wind charge launches you, in blocks, used for the shown launch height.", impact = "Only changes the number on the ability's tooltip.")
    double vanillaLaunchBlocks = 7D;
    @ConfigDoc(value = "Blocks around the charge's burst that hurt creatures.", impact = "Higher values reach more creatures.")
    double burstRadius = 2.5D;
    @ConfigDoc(value = "Blocks from you within which a burst boosts your launch.", impact = "Higher values let a burst a little way off still lift you.")
    double selfRadius = 2D;
    @ConfigDoc(value = "Upward speed below which a burst is not read as a launch.", impact = "Higher values ignore weak pushes.")
    double minLaunchSpeed = 0.2D;
    @ConfigDoc(value = "Breeze rods spent for each restock.", impact = "Higher values make restocking cost more.")
    int rodsPerRestock = 1;
    @ConfigDoc(value = "Overbuilt wind charges crafted from one restock.", impact = "Higher values refill a bigger stack; the crafting recipe makes four.")
    int chargesPerRod = 4;
  }
}
