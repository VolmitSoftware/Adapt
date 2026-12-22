package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Architect leading Brewing, first ability: sneak-place blocks with a splash or lingering potion in the off hand and
 * the brew sets into them. Every two seconds creatures standing on one get its effects: helpful ones reach players
 * and pets, harmful ones reach unfarmed hostile mobs and players the owner may hurt. A creature the soak kills drops
 * nothing.
 */
public final class TincturedMortar extends PairAbility<TincturedMortar.Config> {
  /** Stains one anchor carries: four arguments each, inside the cue's 32. */
  static final int GROUP = 7;
  private static final DataKey<Integer> SET = DataKey.adapt("tinctured-mortar-set", DataCodecs.INT);
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Id DRIP = Id.minecraft("block.pointed_dripstone.drip_water");
  private static final Rgb STAIN = Rgb.of(0x8A4FA0);
  private static final double NARROW = 0.6D;
  private static final AtomicInteger STAMPS = new AtomicInteger();
  private static final Id MAGIC = Id.minecraft("magic");
  private static final double HARMING = 6D;
  private static final Set<DamageCause> SOAK_CAUSES = Set.of(DamageCause.MAGIC, DamageCause.WITHER, DamageCause.POISON);
  private final Map<BlockRef, Tincture> tinctured = new ConcurrentHashMap<>();
  private final Map<String, List<BlockRef>> groups = new ConcurrentHashMap<>();
  private final Map<String, Placed> anchors = new ConcurrentHashMap<>();
  private final Map<UUID, Long> instants = new ConcurrentHashMap<>();
  private final Map<UUID, Long> soaked = new ConcurrentHashMap<>();

  public TincturedMortar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lastsMillisByLevel, level), 0), 2);
  }

  /**
   * One tinctured block: its owner, the effects it gives, when it runs dry, the block type it was set into, its stain
   * (null on a top too narrow for one), the stain's colour and the anchor group it is drawn in.
   */
  record Tincture(UUID owner, List<EffectInstance> effects, long untilMillis, Id type, @Nullable Spot spot, Rgb colour,
                  @Nullable String group) {
  }

  /** Where a stain lies and how wide it is. */
  record Spot(Vec3 centre, double radius) {
  }

  /** A placed group anchor and the tick it runs out on its own. */
  private record Placed(Anchor anchor, long untilMillis) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    ItemRef off = player.inventory().offHand();
    if (!(!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_SNEAK_PLACE) ? BindingRoute.down(player, ArchitectDeclarations.BIND_SNEAK_PLACE) : player.isSneaking()) || e.hand() != Hand.MAIN_HAND || !thrown(off)
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().center(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled() && tinctured.containsKey(e.block())) {
      end(e.block(), true);
    }
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    instants.values().removeIf((Long at) -> now - at >= getConfig().instantSpacingMillis);
    soaked.values().removeIf((Long until) -> until < now);
    if (tinctured.isEmpty()) {
      return;
    }
    for (Map.Entry<BlockRef, Tincture> entry : List.copyOf(tinctured.entrySet())) {
      BlockRef block = entry.getKey();
      Tincture tincture = entry.getValue();
      if (tincture.untilMillis() < now) {
        end(block, false);
        continue;
      }
      if (!block.world().isChunkLoaded(block.x() >> 4, block.z() >> 4)) {
        continue;
      }
      if (block.isAir() || !block.type().equals(tincture.type())) {
        end(block, true);
        continue;
      }
      AdaptApi.scheduler().runAt(block.location(), () -> soak(block, tincture));
    }
  }

  private void soak(BlockRef block, Tincture tincture) {
    Box above = Box.around(block.center().position().add(0D, 0.9D, 0D), 0.5D, 0.45D, 0.5D);
    int ticks = (int) (getConfig().refreshMillis / 50L) + 20;
    PlayerRef owner = AdaptApi.platform().host().player(tincture.owner());
    PlayerRef online = owner != null && owner.isOnline() ? owner : null;
    for (EntityRef entity : block.world().entitiesIn(above, (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      AdaptApi.scheduler().runEntity(living, () -> dose(living, tincture, online, ticks));
    }
  }

  /**
   * Gives {@code living} the brew's share for it: helpful effects to players and pets, harmful ones to unfarmed hostile
   * mobs and to players the owner may hurt. Healing and Harming land at most once per spacing per creature.
   */
  private void dose(LivingRef living, Tincture tincture, @Nullable PlayerRef owner, int ticks) {
    boolean friend = living instanceof PlayerRef || living.tameOwner() != null;
    boolean foe = foe(living, owner);
    long now = System.currentTimeMillis();
    Long last = instants.get(living.uuid());
    boolean instantReady = last == null || now - last >= getConfig().instantSpacingMillis;
    boolean instantGiven = false;
    for (EffectInstance effect : tincture.effects()) {
      boolean harmful = Brews.harmful(effect.type());
      if (harmful ? !foe : !friend) {
        continue;
      }
      if (Brews.instant(effect.type())) {
        if (!instantReady) {
          continue;
        }
        instantGiven = true;
        if (Brews.INSTANT_DAMAGE.equals(effect.type())) {
          soaked.put(living.uuid(), now + getConfig().instantSpacingMillis);
          double damage = HARMING * (1 << Math.min(4, effect.amplifier()));
          if (owner != null) {
            AbilityDamage.dealAs(living, damage, MAGIC, owner);
          } else {
            living.damage(damage, MAGIC, null);
          }
        } else {
          Brews.apply(living, List.of(effect), owner);
        }
        continue;
      }
      if (harmful) {
        soaked.put(living.uuid(), now + (ticks * 50L));
      }
      living.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
    }
    if (instantGiven) {
      instants.put(living.uuid(), now);
    }
  }

  /** A target for harmful effects: an unfarmed hostile mob, or a player other than the owner the owner may hurt. */
  private boolean foe(LivingRef living, @Nullable PlayerRef owner) {
    if (living instanceof PlayerRef player) {
      return owner != null && !player.uuid().equals(owner.uuid()) && canDamageTarget(owner, player);
    }
    if (!WitchsShelf.hostile(living)) {
      return false;
    }
    return owner == null ? !MobOrigin.isFarmed(getSkill(), living) : !Mutations.farmed(owner, living);
  }

  /** A creature the soak killed drops nothing and gives no experience, so a soaked floor is no kill floor. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    Long until = soaked.remove(e.entity().uuid());
    instants.remove(e.entity().uuid());
    if (until != null && until >= System.currentTimeMillis() && SOAK_CAUSES.contains(e.cause())) {
      e.drops().clear();
      e.setDroppedExp(0);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockPlaceEvent e = context(BlockPlaceEvent.class);
    PlayerRef player = use.player();
    ItemRef off = player.inventory().offHand();
    Optional<PotionContents> contents = off == null ? Optional.empty() : off.potionContents();
    if (e == null || contents.isEmpty() || tinctured.size() >= getConfig().maxBlocks) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = new ArrayList<>(BrewingDoses.effects(contents.get()));
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    Rgb colour = contents.get().color() == null ? STAIN : contents.get().color();
    Spot spot = spot(e.block().collisionBoxes());
    long until = System.currentTimeMillis() + byLevel(getConfig().lastsMillisByLevel, use.level());
    Tincture tincture = new Tincture(player.uuid(), List.copyOf(effects), until, e.block().type(), spot, colour, null);
    int set = (off.data().get(SET) == null ? 0 : off.data().get(SET)) + 1;
    if (set >= byLevel(getConfig().blocksByLevel, use.level())) {
      if (off.amount() > 1) {
        off.setAmount(off.amount() - 1);
        off.data().remove(SET);
        player.inventory().setOffHand(off);
        Erasing.give(player, AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1), e.block());
      } else {
        player.inventory().setOffHand(AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1));
      }
    } else {
      off.data().set(SET, set);
      player.inventory().setOffHand(off);
    }
    stain(e.block(), tincture, player);
    Loc at = spot == null ? e.block().center() : new Loc(e.block().world(), spot.centre().x(), spot.centre().y(), spot.centre().z());
    double radius = spot == null ? 0.46D : spot.radius();
    cue(at, new FxCue(ArchitectDeclarations.Cues.TINCTURE_SET, FxArgs.builder().color("color", colour).number("radius", radius)
            .build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> ArchitectPlain.flat(fallback, Particles.dust(colour, 0.8F), 6, new Vec3(0D, 0.03D, 0D), Vec3.UP,
                0D, radius)
            .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.4F, 1.5F)
            .sound(DRIP, 0.4F, 1.2F));
    return Outcome.INSTANT;
  }

  /**
   * Where the stain of a block with {@code boxes} lies: on its highest collision box, 0.02 above it, as wide as that
   * top allows; null with no box or a top narrower than 0.6 (walls, fences, panes).
   */
  static @Nullable Spot spot(List<Box> boxes) {
    Box top = null;
    for (Box box : boxes) {
      if (top == null || box.maxY() > top.maxY()) {
        top = box;
      }
    }
    if (top == null || Math.min(top.widthX(), top.widthZ()) < NARROW) {
      return null;
    }
    Vec3 centre = top.center();
    return new Spot(new Vec3(centre.x(), top.maxY() + 0.02D, centre.z()), 0.46D * Math.min(1D, Math.min(top.widthX(), top.widthZ())));
  }

  /** Lays {@code tincture}'s stain: into its owner's anchor group for the chunk, or as its own timed cue without anchors. */
  private void stain(BlockRef block, Tincture tincture, PlayerRef player) {
    if (tincture.spot() == null) {
      tinctured.put(block, tincture);
      return;
    }
    AnchorPort anchors = AnchorPort.current();
    if (!anchors.available()) {
      tinctured.put(block, tincture);
      long now = System.currentTimeMillis();
      FxArgs args = stains(List.of(tincture), now, STAMPS.incrementAndGet()).text("key", key(block)).build();
      Vec3 c = tincture.spot().centre();
      cue(new Loc(block.world(), c.x(), c.y(), c.z()), new FxCue(ArchitectDeclarations.Cues.TINCTURE_STAIN, args),
          FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          });
      return;
    }
    String group = null;
    for (int n = 0; group == null; n++) {
      String candidate = tincture.owner() + ":" + (block.x() >> 4) + ":" + (block.z() >> 4) + ":" + n;
      List<BlockRef> members = groups.computeIfAbsent(candidate, (String k) -> new CopyOnWriteArrayList<>());
      if (members.size() < GROUP) {
        members.add(block);
        group = candidate;
      }
    }
    tinctured.put(block, new Tincture(tincture.owner(), tincture.effects(), tincture.untilMillis(), tincture.type(),
        tincture.spot(), tincture.colour(), group));
    refresh(group);
  }

  /** Ends the tincture on {@code block}; {@code early} when it went before running dry, so a lone timed stain is cleared. */
  private void end(BlockRef block, boolean early) {
    Tincture tincture = tinctured.remove(block);
    if (tincture == null || tincture.spot() == null) {
      return;
    }
    if (tincture.group() != null) {
      List<BlockRef> members = groups.get(tincture.group());
      if (members != null) {
        members.remove(block);
      }
      refresh(tincture.group());
    } else if (early) {
      Vec3 c = tincture.spot().centre();
      cue(new Loc(block.world(), c.x(), c.y(), c.z()), new FxCue(ArchitectDeclarations.Cues.TINCTURE_STAIN,
              FxArgs.builder().text("key", key(block)).integer("stamp", STAMPS.incrementAndGet()).flag("clear", true).build()),
          FxPriority.AMBIENT, FxKind.AESTHETIC, null, (FxEmitter fallback) -> {
          });
    }
  }

  /** Sends {@code group}'s stains to its anchor, placing the anchor when it has none or would run out too soon. */
  private void refresh(String group) {
    List<BlockRef> members = groups.getOrDefault(group, List.of());
    List<Tincture> stains = new ArrayList<>();
    for (BlockRef member : members) {
      Tincture tincture = tinctured.get(member);
      if (tincture != null) {
        stains.add(tincture);
      }
    }
    Placed placed = anchors.get(group);
    if (stains.isEmpty()) {
      groups.remove(group);
      if (placed != null) {
        anchors.remove(group);
        placed.anchor().remove();
      }
      return;
    }
    long now = System.currentTimeMillis();
    long latest = 0L;
    for (Tincture tincture : stains) {
      latest = Math.max(latest, tincture.untilMillis());
    }
    long until = latest;
    FxArgs args = stains(stains, now, STAMPS.incrementAndGet()).build();
    if (placed != null && placed.anchor().active() && placed.untilMillis() >= until) {
      placed.anchor().update(args);
      return;
    }
    if (placed != null) {
      placed.anchor().remove();
    }
    Vec3 first = stains.get(0).spot().centre();
    BlockRef block = members.get(0);
    int ticks = (int) Math.max(1L, (until - now) / 50L);
    AnchorPort.current().place(new Loc(block.world(), first.x(), first.y(), first.z()),
            new AnchorSpec(getId(), group, new FxCue(ArchitectDeclarations.Cues.TINCTURE_STAIN, args), ticks, false))
        .ifPresentOrElse((Anchor anchor) -> anchors.put(group, new Placed(anchor, until)), () -> anchors.remove(group));
  }

  /** The stain arguments for {@code stains}: p, r, c and ticks left e for each, the longest as ticks, and the stamp. */
  static FxArgs.Builder stains(List<Tincture> stains, long now, int stamp) {
    FxArgs.Builder args = FxArgs.builder();
    int longest = 1;
    for (int i = 0; i < Math.min(GROUP, stains.size()); i++) {
      Tincture tincture = stains.get(i);
      int left = (int) Math.max(1L, (tincture.untilMillis() - now) / 50L);
      longest = Math.max(longest, left);
      args.vector("p" + i, tincture.spot().centre()).number("r" + i, tincture.spot().radius()).color("c" + i, tincture.colour())
          .integer("e" + i, left);
    }
    return args.integer("ticks", longest).integer("stamp", stamp);
  }

  private static String key(BlockRef block) {
    return block.x() + "," + block.y() + "," + block.z();
  }

  private static boolean thrown(ItemRef item) {
    return item != null && !item.isEmpty()
        && (item.type().equals(Id.minecraft("splash_potion")) || item.type().equals(Id.minecraft("lingering_potion")));
  }

  @ConfigDescription("Sneak-placed blocks take the brew in your off hand and give its effect to creatures standing on them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one potion sets into at levels 1, 2 and 3.", impact = "Higher values stretch a potion over more blocks.")
    int[] blocksByLevel = {4, 6, 8};
    @ConfigDoc(value = "How long a block keeps the brew at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep floors brewed longer.")
    long[] lastsMillisByLevel = {20_000L, 40_000L, 60_000L};
    @ConfigDoc(value = "How often creatures on a block get its effect again, in milliseconds.", impact = "Lower values refresh effects sooner.")
    long refreshMillis = 2_000L;
    @ConfigDoc(value = "Most brewed blocks on the server at once.", impact = "Higher values allow more brewed floors at more cost.")
    int maxBlocks = 256;
    @ConfigDoc(value = "Least time between two Healing or Harming doses on one creature, in milliseconds.", impact = "Lower values let instant brews land more often.")
    long instantSpacingMillis = 6_000L;
  }
}
