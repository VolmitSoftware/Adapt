package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.FireworkPort;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Crafting, third ability: iron and copper golems with starred rockets in their cargo or home chest
 * fire them crossbow style at the hostile mobs their owner or the owner's golems are fighting. The blasts hit hostile
 * mobs only, harder by level, and a rocket that rolled Masterwork when its owner crafted it counts one star more.
 */
public final class PowderGallery extends PairAbility<PowderGallery.Config> {
  /** Set once when a starred rocket is crafted: 1 when it rolled the Masterwork star, 0 when it missed. */
  static final DataKey<Byte> STAR = DataKey.adapt("powder_star", DataCodecs.BYTE);
  private static final Id ROCKET = Id.minecraft("firework_rocket");
  private static final Id FIREWORK_STAR = Id.minecraft("firework_star");
  private static final int MAX_FLIGHT = 3;
  private final Golems.Cooldowns gunners = new Golems.Cooldowns();
  private final Map<UUID, Shot> shots = new ConcurrentHashMap<>();

  public PowderGallery(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("firework_rocket"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().intervalTicksByLevel, level) / 20D, 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().fireMultiplierByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().gunnersByLevel, level), 0), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    gunners.clear();
    shots.clear();
    super.unregister();
  }

  /** A starred rocket the player crafts rolls Crafting's Masterwork chance once and keeps the outcome. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    ItemRef result = e.currentItem();
    PlayerRef player = e.player();
    if (e.isCancelled() || result == null || result.isEmpty() || !ROCKET.equals(result.type()) || result.data().get(STAR) != null
        || !starredMatrix(e.matrix()) || getActiveLevel(player) <= 0) {
      return;
    }
    CraftingMasterwork masterwork = PairAbility.owned(CraftingMasterwork.ID, CraftingMasterwork.class);
    int masterworkLevel = Golems.level(masterwork, player);
    if (masterworkLevel <= 0) {
      return;
    }
    boolean landed = ThreadLocalRandom.current().nextDouble() < masterwork.getRollChance(masterworkLevel);
    ItemRef stamped = result.copy();
    stamped.data().set(STAR, landed ? (byte) 1 : (byte) 0);
    if (landed) {
      List<String> lore = new ArrayList<>(stamped.lore());
      lore.add(TextFormat.LIGHT_PURPLE + Text.key(PairMessages.signatureKey(getSlot()) + ".star").resolve());
      stamped.setLore(lore);
    }
    e.setCurrentItem(stamped);
  }

  private static boolean starredMatrix(List<ItemRef> matrix) {
    for (ItemRef item : matrix) {
      if (item != null && !item.isEmpty() && FIREWORK_STAR.equals(item.type())) {
        return true;
      }
    }
    return false;
  }

  /** Our rockets' blasts: harder on hostile mobs, nothing on players, pets, golems or anything friendly. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Shot shot = e.damager() instanceof ProjectileRef rocket ? shots.get(rocket.uuid()) : null;
    if (shot == null || e.isCancelled()) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(shot.owner());
    if (owner == null || !(e.entity() instanceof LivingRef victim) || !hostile(owner, victim)) {
      e.setCancelled(true);
      return;
    }
    e.setDamage((e.damage() + (shot.masterwork() ? getConfig().masterworkStarDamage : 0D)) * shot.multiplier());
  }

  private boolean hostile(PlayerRef owner, LivingRef victim) {
    return !(victim instanceof PlayerRef) && victim.tameOwner() == null && Golems.of(victim).isEmpty() && !TargetRules.claimed(victim)
        && (victim.has(EntityTrait.MONSTER) || victim.has(EntityTrait.ENEMY)) && TargetRules.harmable(this, owner, victim);
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  /** Lets up to the level's number of gunners fire at mobs the player or the player's golems are fighting. */
  void pulse(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !requirementsMet(player) || !FireworkPort.current().available()) {
      return;
    }
    long now = System.currentTimeMillis();
    shots.values().removeIf((Shot shot) -> shot.until() < now);
    List<GolemHandle> golems = new ArrayList<>(Golems.all(player.uuid()));
    Set<UUID> fought = new HashSet<>();
    for (GolemHandle golem : golems) {
      LivingRef target = golem.entity().target();
      if (target != null && !target.isDead()) {
        fought.add(target.uuid());
      }
    }
    Loc center = player.location();
    golems.sort((GolemHandle a, GolemHandle b) -> Double.compare(a.entity().location().distanceSquared(center),
        b.entity().location().distanceSquared(center)));
    int firing = 0;
    for (GolemHandle golem : golems) {
      if (firing >= byLevel(getConfig().gunnersByLevel, level)) {
        return;
      }
      if (golem.body() != GolemBody.IRON && golem.body() != GolemBody.COPPER || !Golems.awake(golem)) {
        continue;
      }
      LivingRef target = target(player, golem.entity(), fought);
      Ammo ammo = target == null ? null : ammo(golem);
      if (ammo == null) {
        continue;
      }
      firing++;
      long interval = byLevel(getConfig().intervalTicksByLevel, level) * 50L;
      if (gunners.take(golem.id(), now, interval) && fire(player, golem.entity(), target, ammo, level, now)) {
        HudStatus.cooldown(player, this, interval);
      }
    }
  }

  /** The nearest mob in range and in sight of the gunner that the player or the player's golems are fighting. */
  private @Nullable LivingRef target(PlayerRef owner, MobRef gunner, Set<UUID> fought) {
    double min = getConfig().minRange * getConfig().minRange;
    double max = getConfig().maxRange;
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef near : gunner.nearbyEntities(max, max, max)) {
      if (!(near instanceof LivingRef mob) || mob.isDead() || !hostile(owner, mob)) {
        continue;
      }
      double distance = mob.location().distanceSquared(gunner.location());
      if (distance < min || distance > max * max || distance >= bestDistance || !fighting(owner, mob, fought) || !gunner.hasLineOfSight(mob)) {
        continue;
      }
      best = mob;
      bestDistance = distance;
    }
    return best;
  }

  private boolean fighting(PlayerRef owner, LivingRef mob, Set<UUID> fought) {
    long window = getConfig().fightMillis;
    return fought.contains(mob.uuid()) || CombatTag.hit(owner, mob, CombatTag.Via.ANY, window) || CombatTag.hitBy(owner, mob, window);
  }

  private boolean fire(PlayerRef owner, MobRef gunner, LivingRef target, Ammo ammo, int level, long now) {
    Loc from = gunner.location().add(0D, gunner.height() * 0.75D, 0D);
    Vec3 aim = target.location().position().add(0D, target.height() * 0.5D, 0D).subtract(from.position());
    if (aim.lengthSquared() < 1.0E-6D) {
      return false;
    }
    ItemRef rocket = ammo.take();
    if (rocket == null) {
      return false;
    }
    ProjectileRef shot = FireworkPort.current().launch(from, aim.normalize().multiply(getConfig().shotSpeed), rocket, gunner);
    if (shot == null) {
      return false;
    }
    Byte star = rocket.data().get(STAR);
    shots.put(shot.uuid(), new Shot(owner.uuid(), byLevel(getConfig().fireMultiplierByLevel, level), star != null && star == 1,
        now + getConfig().shotLifeMillis));
    show(owner, gunner, from, aim);
    return true;
  }

  /** A muzzle ring opens at the golem's raised arm along the shot. */
  private void show(PlayerRef owner, MobRef gunner, Loc from, Vec3 aim) {
    Vec3 along = aim.normalize();
    boolean copper = Golems.of(gunner).map((GolemHandle handle) -> handle.body() == GolemBody.COPPER).orElse(false);
    cue(from, new FxCue(GolemancyDeclarations.CUE_POWDER_GALLERY, FxArgs.builder().vector("aim", along).flag("copper", copper).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx.particle(Particles.SMOKE, 3, along.x() * 0.4D, along.y() * 0.4D,
            along.z() * 0.4D, 0.05D, 0.02D));
  }

  /** Where the gunner's next rocket comes from: its cargo first, then its home chest when that is close enough. */
  private @Nullable Ammo ammo(GolemHandle golem) {
    List<String> carried = new ArrayList<>(golem.state().carried());
    for (int index = 0; index < carried.size(); index++) {
      ItemRef item = decode(carried.get(index));
      if (item != null && starred(item)) {
        int at = index;
        return () -> {
          ItemRef left = item.amount() > 1 ? item.copyWithAmount(item.amount() - 1) : null;
          if (left == null) {
            carried.remove(at);
          } else {
            carried.set(at, GolemState.encodeItem(left));
          }
          golem.setCarriedEncoded(carried);
          return item.copyWithAmount(1);
        };
      }
    }
    GolemAnchor home = golem.state().homeChest();
    Loc at = golem.entity().location();
    double reach = getConfig().ammoChestReach;
    if (home == null || Math.pow(at.x() - home.x(), 2) + Math.pow(at.y() - home.y(), 2) + Math.pow(at.z() - home.z(), 2) > reach * reach) {
      return null;
    }
    InventoryRef chest = Golems.homeChest(golem);
    for (int slot = 0; chest != null && slot < chest.size(); slot++) {
      ItemRef item = chest.item(slot);
      if (item != null && !item.isEmpty() && starred(item)) {
        int index = slot;
        return () -> {
          if (item.amount() > 1) {
            chest.setItem(index, item.copyWithAmount(item.amount() - 1));
          } else {
            chest.clear(index);
          }
          return item.copyWithAmount(1);
        };
      }
    }
    return null;
  }

  /** A rocket with at least one star: stamped at its craft, or unlike every starless rocket of any flight. */
  static boolean starred(ItemRef item) {
    if (!ROCKET.equals(item.type())) {
      return false;
    }
    if (item.data().get(STAR) != null) {
      return true;
    }
    ItemRef one = item.copyWithAmount(1);
    for (int flight = 0; flight <= MAX_FLIGHT; flight++) {
      ItemRef starless = FireworkPort.current().rocket(flight, List.of());
      if (starless == null || starless.isSimilar(one)) {
        return false;
      }
    }
    return true;
  }

  private static @Nullable ItemRef decode(String encoded) {
    try {
      return GolemState.decodeItem(encoded);
    } catch (RuntimeException unreadable) {
      return null;
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  private interface Ammo {
    @Nullable ItemRef take();
  }

  private record Shot(UUID owner, double multiplier, boolean masterwork, long until) {
  }

  @ConfigDescription("Iron and copper golems with starred rockets fire them at the hostile mobs you and your golems fight.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks between two rockets from one golem at levels 1, 2 and 3.", impact = "Lower values fire faster.")
    int[] intervalTicksByLevel = {60, 50, 40};
    @ConfigDoc(value = "Factor on a rocket's own blast damage at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] fireMultiplierByLevel = {1D, 1.25D, 1.5D};
    @ConfigDoc(value = "Most golems firing at once at levels 1, 2 and 3.", impact = "Higher values put up more fire.")
    int[] gunnersByLevel = {2, 3, 4};
    @ConfigDoc(value = "Nearest a target may be to the golem, in blocks.", impact = "Lower values let golems fire at close mobs.")
    double minRange = 6D;
    @ConfigDoc(value = "Farthest a target may be from the golem, in blocks.", impact = "Higher values fire across longer gaps.")
    double maxRange = 24D;
    @ConfigDoc(value = "Blocks from the golem its home chest may stand to supply rockets.", impact = "Higher values draw ammunition from farther chests.")
    double ammoChestReach = 16D;
    @ConfigDoc(value = "Milliseconds after a hit dealt or taken that a mob still counts as fought.", impact = "Higher values keep golems firing longer after the last blow.")
    long fightMillis = 8_000L;
    @ConfigDoc(value = "Blocks per tick the rocket leaves the golem at.", impact = "Higher values reach targets sooner.")
    double shotSpeed = 1.6D;
    @ConfigDoc(value = "Blast damage one extra star adds, as vanilla gives each star, before the level factor.", impact = "Higher values make masterwork rockets hit harder.")
    double masterworkStarDamage = 2D;
    @ConfigDoc(value = "Milliseconds a fired rocket's blast still counts as the golem's.", impact = "Raise it if long rockets burst late.")
    long shotLifeMillis = 4_000L;
  }
}
