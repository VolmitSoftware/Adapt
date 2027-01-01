package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/**
 * Axes leading Enchanting, third ability: sneak and right-click the ground with an axe to spend levels on a glyph
 * circle. While the player stands inside, every axe swing's Sundering Cleave arc also strikes every hostile inside the
 * circle at the full hit, with the axe's damage enchantments weighed against each target.
 */
public final class InscribedGround extends PairAbility<InscribedGround.Config> {
  /** The live circle of each player. */
  private final Map<UUID, Circle> circles = playerState();
  /** The circle targets of each player's current swing, struck at the full hit. */
  private final Map<UUID, Echo> echoes = playerState();

  public InscribedGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
    requires(SunderingCleave.ID);
    AxesKit.onCleaveTargets(this, this::inside);
    AxesKit.onCleave(this, this::cleaved);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(radius(level), 0), 1);
    statLore(v, Format.duration(durationMillis(level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef ground = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || ground == null
        || !player.isSneaking() || player.level() < getConfig().levelCost
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    if (fire(player, null, player.location(), false)) {
      e.setUseItem(UseResult.DENY);
      e.setUseBlock(UseResult.DENY);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (player.level() < getConfig().levelCost) {
      return Outcome.MISSED;
    }
    player.giveExpLevels(-getConfig().levelCost);
    int level = use.level();
    double radius = radius(level);
    long millis = durationMillis(level);
    Loc center = player.location();
    circles.put(player.uuid(), new Circle(center, radius, AdaptApi.clock().tick() + Math.max(1L, millis / 50L)));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "axes.inscribed-ground.circles", 1);
    show(player, center, radius, (int) Math.max(1L, millis / 50L));
    return Outcome.QUIET;
  }

  /** The hostiles inside the swinger's circle, nearest first, when the swinger stands inside it. */
  private List<LivingRef> inside(PlayerRef player, LivingRef primary) {
    Circle circle = live(player);
    if (circle == null || getActiveLevel(player) <= 0 || !circle.contains(player.location())) {
      return List.of();
    }
    Vec3 at = player.location().position();
    List<LivingRef> found = new ArrayList<>();
    for (LivingRef creature : AxesKit.around(player, circle.center(), circle.radius() + 0.5D)) {
      if (!creature.uuid().equals(primary.uuid()) && circle.contains(creature.location()) && hostile(creature)) {
        found.add(creature);
      }
    }
    found.sort(Comparator.comparingDouble((LivingRef creature) -> creature.location().position().distanceSquared(at)));
    List<LivingRef> capped = found.size() > getConfig().maxTargets ? found.subList(0, getConfig().maxTargets) : found;
    Set<UUID> ids = new HashSet<>();
    for (LivingRef creature : capped) {
      ids.add(creature.uuid());
    }
    echoes.put(player.uuid(), new Echo(AdaptApi.clock().tick(), ids, 0D));
    return List.copyOf(capped);
  }

  /** The swing's base before the axe's damage enchantments, which each circle target takes with its own. */
  private void cleaved(PlayerRef player, SunderingCleave.Cleave cleave) {
    Echo echo = echoes.get(player.uuid());
    if (echo == null || echo.tick() != AdaptApi.clock().tick() || cleave.hit().isCancelled()) {
      echoes.remove(player.uuid());
      return;
    }
    ItemRef axe = player.inventory().mainHand();
    double base = Math.max(0D, cleave.hit().damage() - EnchantBoost.damageBonus(axe, cleave.primary()));
    Circle circle = live(player);
    Set<UUID> ids = new HashSet<>(echo.targets());
    List<LivingRef> echoed = new ArrayList<>();
    for (LivingRef struck : cleave.arcTargets()) {
      boolean inCircle = circle != null && circle.contains(struck.location()) && hostile(struck);
      if (inCircle && ids.size() < getConfig().maxTargets) {
        ids.add(struck.uuid());
      }
      if (ids.contains(struck.uuid())) {
        echoed.add(struck);
      }
    }
    echoes.put(player.uuid(), new Echo(echo.tick(), ids, base));
    streaks(player, echoed);
  }

  /** Raises each circle target's arc strike to the full hit; a player inside takes the arc's share, capped. */
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!AbilityDamage.dealing() || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Echo echo = echoes.get(player.uuid());
    if (echo == null || AdaptApi.clock().tick() - echo.tick() > getConfig().strikeWindowTicks
        || !echo.targets().contains(target.uuid())) {
      return;
    }
    if (target instanceof PlayerRef) {
      e.setDamage(Math.min(e.damage(), getConfig().playerMaxDamage));
      return;
    }
    double full = echo.base() + EnchantBoost.damageBonus(player.inventory().mainHand(), target);
    e.setDamage(Math.max(e.damage(), full));
  }

  private @Nullable Circle live(PlayerRef player) {
    Circle circle = circles.get(player.uuid());
    if (circle != null && AdaptApi.clock().tick() >= circle.expiresAtTick()) {
      circles.remove(player.uuid(), circle);
      return null;
    }
    return circle;
  }

  private static boolean hostile(LivingRef creature) {
    return creature instanceof PlayerRef || creature.has(EntityTrait.ENEMY) || creature.has(EntityTrait.MONSTER);
  }

  /** The glyph ring settles on the ground: a laid ring on the mod tier, a glyph ring model on the pack tier, dust on plain. */
  private void show(PlayerRef player, Loc center, double radius, int ticks) {
    Loc ground = center.add(0D, 0.05D, 0D);
    PackScene scene = PackScene.open(this, ground, 48D, ticks + 12, FxKind.AESTHETIC, player, 1D);
    if (scene != null) {
      double size = radius * 2D / 3D;
      scene.part(PackLook.GLYPH_RING, SkillMaterial.ENCHANTING_INK, Vec3.ZERO, new Vec3(size, size, size),
          Quat.axisAngle(1F, 0F, 0F, (float) (-Math.PI / 2D)), 0.02D);
      scene.show();
      scene.later(ticks, () -> scene.end(6, 1D));
    }
    FxArgs args = FxArgs.builder().number("radius", radius).integer("ticks", ticks).build();
    cue(ground, new FxCue(AxesDeclarations.CUE_INSCRIBED_GROUND, args), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> ring(fx, radius).sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.0F));
    int pulse = Math.max(1, getConfig().plainPulseTicks);
    for (int at = pulse; at < ticks; at += pulse) {
      AdaptApi.scheduler().runAt(ground, () -> cue(ground, new FxCue(AxesDeclarations.CUE_INSCRIBED_GROUND,
              FxArgs.builder().flag("pulse", true).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> ring(fx, radius)), at);
    }
  }

  private static FxEmitter ring(FxEmitter fx, double radius) {
    return fx.ring(Particles.ENCHANT, radius, (int) Math.round(radius * 6D), 0.1D)
        .ring(Particles.dust(SkillMaterial.ENCHANTING_INK, 0.6F), radius, (int) Math.round(radius * 4D), 0.05D);
  }

  /** A short glyph streak from the swinger to each circle target and one chime for the swing. */
  private void streaks(PlayerRef player, List<LivingRef> echoed) {
    Loc from = player.location().add(0D, 1.0D, 0D);
    boolean chime = true;
    for (LivingRef struck : echoed) {
      Vec3 to = struck.location().position().add(0D, struck.height() * 0.5D, 0D);
      FxArgs args = FxArgs.builder().flag("echo", true).flag("chime", chime).vector("to", to).build();
      boolean first = chime;
      cue(from, new FxCue(AxesDeclarations.CUE_INSCRIBED_GROUND, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> {
            Vec3 along = to.subtract(from.position());
            fx.line(Particles.dust(SkillMaterial.ENCHANTING_INK, 0.5F), along.x(), along.y(), along.z(), 6);
            if (first) {
              fx.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.3F);
            }
          });
      chime = false;
    }
  }

  double radius(int level) {
    return Math.max(0D, byLevel(getConfig().radiusByLevel, level));
  }

  long durationMillis(int level) {
    return Math.max(0L, (long) (byLevel(getConfig().secondsByLevel, level) * 1000D));
  }

  @Override
  public void unregister() {
    circles.clear();
    echoes.clear();
    super.unregister();
  }

  private record Circle(Loc center, double radius, long expiresAtTick) {
    boolean contains(Loc at) {
      if (at == null || at.world() == null || center.world() == null || !at.world().uid().equals(center.world().uid())) {
        return false;
      }
      double dx = at.x() - center.x();
      double dz = at.z() - center.z();
      return dx * dx + dz * dz <= radius * radius && Math.abs(at.y() - center.y()) <= radius;
    }
  }

  /** One swing's circle targets and the base damage before the axe's damage enchantments. */
  private record Echo(long tick, Set<UUID> targets, double base) {
  }

  @ConfigDescription("Sneak and right-click the ground with an axe to spend levels on a glyph circle where every axe swing strikes everything inside.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Circle radius in blocks at levels 1, 2 and 3.", impact = "Higher values cover more of a crowd.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How long the circle lasts in seconds at levels 1, 2 and 3.", impact = "Higher values keep the stand going longer.")
    double[] secondsByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Experience levels a circle costs.", impact = "Higher values make each circle a bigger spend.")
    int levelCost = 2;
    @ConfigDoc(value = "Most circle targets one swing strikes.", impact = "Higher values hit larger crowds.")
    int maxTargets = 12;
    @ConfigDoc(value = "Most damage a player inside the circle takes from one echoed swing.", impact = "Lower values make the circle gentler in PvP.")
    double playerMaxDamage = 4D;
    @ConfigDoc(value = "Ticks an echoed strike may lag behind its swing and still count.", impact = "Higher values tolerate a slower server.")
    int strikeWindowTicks = 2;
    @ConfigDoc(value = "Ticks between redraws of the ring for players without the Adapt client.", impact = "Lower values keep the plain ring steadier at more particles.")
    int plainPulseTicks = 20;

    public Config() {
      cooldownMillisByLevel = new long[]{25_000L, 20_000L, 15_000L};
    }
  }
}
