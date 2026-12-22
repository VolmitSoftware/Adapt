package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingEchoes;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstones;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingRerolls;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** What several Enchanting abilities share: charging a held book as Echo of Knowledge does, and paying for a reroll. */
public final class EnchantingPairKit {
  /** Echo of Knowledge's default charge for one enchantment level. */
  static final int ECHO_THRESHOLD = 120;
  /** The off hand's slot in Bukkit's player inventory numbering. */
  static final int OFF_HAND_SLOT = 40;
  private static final int HOTBAR_SLOTS = 9;
  private static final double HIP_HEIGHT = 0.9D;
  static final double PACK_REACH = 48D;
  static final int PACK_FLIGHT_TICKS = 5;
  private static final double PACK_FLIGHT_SIZE = 0.3D;

  private EnchantingPairKit() {
  }

  /** An enchanted book holding at least one stored enchantment. */
  static boolean isChargeableBook(@Nullable ItemRef item) {
    return ItemKinds.isItem(item) && EnchantingBooks.ENCHANTED_BOOK.equals(item.type()) && !item.storedEnchantments().isEmpty();
  }

  /** The hand holding a chargeable book, main hand first, among the hands allowed; null for none. */
  static @Nullable Hand bookHand(PlayerRef player, boolean main, boolean off) {
    PlayerInventoryRef inventory = player.inventory();
    if (main && isChargeableBook(inventory.mainHand())) {
      return Hand.MAIN_HAND;
    }
    if (off && isChargeableBook(inventory.offHand())) {
      return Hand.OFF_HAND;
    }
    return null;
  }

  /**
   * The inventory slot of the chargeable book the player carries closest to hand: the main hand, then the off hand
   * ({@link #OFF_HAND_SLOT}), then hotbar slots 0 to 8 in order; -1 for none.
   */
  public static int bookSlot(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    if (isChargeableBook(inventory.mainHand())) {
      return inventory.heldSlot();
    }
    if (isChargeableBook(inventory.offHand())) {
      return OFF_HAND_SLOT;
    }
    for (int slot = 0; slot < HOTBAR_SLOTS; slot++) {
      if (isChargeableBook(inventory.item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  /**
   * Adds {@code gain} charge to the book in {@code hand}, raising one of its enchantments a level when it fills, as
   * Echo of Knowledge does. True when the book changed.
   */
  static boolean charge(PlayerRef player, Hand hand, int gain) {
    return chargeSlot(player, hand == Hand.MAIN_HAND ? player.inventory().heldSlot() : OFF_HAND_SLOT, gain);
  }

  /** As {@link #charge}, for the book in inventory {@code slot}, such as one {@link #bookSlot} found. */
  public static boolean chargeSlot(PlayerRef player, int slot, int gain) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef held = slot < 0 ? null : inventory.item(slot);
    if (gain <= 0 || !isChargeableBook(held)) {
      return false;
    }
    ItemRef book = held.copy();
    EnchantingEchoes.Charge charge = EnchantingEchoes.charge(book, gain, ECHO_THRESHOLD);
    if (!charge.changed()) {
      return false;
    }
    inventory.setItem(slot, book);
    if (charge.upgraded() != null) {
      EnchantingEchoes.announce(player, charge.upgraded());
    }
    return true;
  }

  /**
   * Where the book in inventory {@code slot} sits for an effect: the hand point of the hand holding it, or the hip for
   * a book carried on the hotbar.
   */
  static Loc bookPoint(PlayerRef player, int slot) {
    if (slot == OFF_HAND_SLOT) {
      return FxAnchors.hand(player, Hand.OFF_HAND);
    }
    if (slot == player.inventory().heldSlot()) {
      return FxAnchors.hand(player, Hand.MAIN_HAND);
    }
    return player.location().add(0D, HIP_HEIGHT, 0D);
  }

  /**
   * The living non-player that dealt this hit: a mob that struck directly, or the mob that shot the projectile. Null for
   * a player, a player's projectile, or anything else.
   */
  static @Nullable LivingRef nonPlayerAttacker(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef projectile) {
      return projectile.shooter() instanceof LivingRef shooter && !(shooter instanceof PlayerRef) ? shooter : null;
    }
    return e.damager() instanceof LivingRef living && !(living instanceof PlayerRef)
        && !living.uuid().equals(e.entity().uuid()) ? living : null;
  }

  /** No arguments beyond a feed's own. */
  static final Consumer<FxArgs.Builder> NO_EXTRA = (FxArgs.Builder args) -> {
  };

  /**
   * Plays {@code cue} at {@code from} for what charged the book in {@code hand}: the feed path from {@code from} to the
   * book bowed by {@code lift}, {@code spark}, {@code stream} and {@code tint} where set, and whatever {@code extra}
   * adds. {@code fallback} plays at {@code from} where the cue does not.
   */
  static void feedBook(ContentComponent owner, Id cue, Loc from, PlayerRef player, Hand hand, @Nullable ParticleSpec spark,
                       @Nullable ParticleSpec stream, @Nullable Rgb tint, double lift, Consumer<FxArgs.Builder> extra,
                       Consumer<FxEmitter> fallback) {
    feedBook(owner, cue, from, player, hand == Hand.MAIN_HAND ? player.inventory().heldSlot() : OFF_HAND_SLOT, spark,
        stream, tint, lift, extra, fallback);
  }

  /** As the hand form, for the book in inventory {@code slot}: it flows to {@link #bookPoint}. */
  static void feedBook(ContentComponent owner, Id cue, Loc from, PlayerRef player, int slot, @Nullable ParticleSpec spark,
                       @Nullable ParticleSpec stream, @Nullable Rgb tint, double lift, Consumer<FxArgs.Builder> extra,
                       Consumer<FxEmitter> fallback) {
    FxArgs.Builder args = EnchantingCues.feedArgs(from, from, bookPoint(player, slot), spark == null ? null : spark.type(),
        stream == null ? null : stream.type(), tint, lift);
    extra.accept(args);
    EnchantingCues.play(owner, from, cue, args.build(), FxPriority.AMBIENT, player, fallback);
  }

  /**
   * The fallback of a feed cue: three {@code enchant} particles leaving {@code from} toward {@code book} and a quiet
   * page turn, after whatever {@code partner} draws at the source.
   */
  static Consumer<FxEmitter> feedFallback(Loc from, Loc book, Consumer<FxEmitter> partner) {
    Vec3 toward = book.position().subtract(from.position());
    return (FxEmitter fx) -> {
      partner.accept(fx);
      fx.trail(Particles.ENCHANT, toward.x(), toward.y(), toward.z(), toward.length() * 0.6D, 3)
          .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.35F, 1.3F);
    };
  }

  /** For pack holders without cues: {@code look} at {@code at}, {@code size} blocks across and leaning by {@code tilt}, for {@code ticks}. */
  static void packMark(ContentComponent owner, Loc at, @Nullable PlayerRef cause, PackLook look, @Nullable Rgb tint, Vec3 size,
                       Quat tilt, int ticks) {
    PackScene scene = PackScene.open(owner, at, PACK_REACH, ticks + 12, FxKind.AESTHETIC, cause, 1D);
    if (scene == null) {
      return;
    }
    scene.part(look, tint, Vec3.ZERO, size, tilt, 0D);
    scene.show();
    scene.later(Math.max(1, ticks), () -> scene.end(4, 1D));
  }

  /** As {@link #packMark}, the look rising {@code rise} blocks over {@code ticks} before it fades. */
  static void packRise(ContentComponent owner, Loc at, @Nullable PlayerRef cause, PackLook look, @Nullable Rgb tint, Vec3 size,
                       double rise, int ticks) {
    PackScene scene = PackScene.open(owner, at, PACK_REACH, ticks + 12, FxKind.AESTHETIC, cause, 1D);
    if (scene == null) {
      return;
    }
    int part = scene.part(look, tint, Vec3.ZERO, size, Quat.IDENTITY, 0D);
    scene.show();
    scene.later(1, () -> scene.move(part, new Vec3(0D, rise, 0D), size, Math.max(1, ticks - 1)));
    scene.later(Math.max(1, ticks), () -> scene.end(4, 1D));
  }

  /**
   * For pack holders without cues: the enchanting flight mark carried from {@code from} to {@code to} on an arc
   * {@code lift} high over {@link #PACK_FLIGHT_TICKS}, shrinking away over the last two.
   */
  static void packFlight(ContentComponent owner, Loc from, Loc to, @Nullable PlayerRef cause, double lift) {
    PackScene scene = PackScene.open(owner, from, PACK_REACH, PACK_FLIGHT_TICKS + 8, FxKind.AESTHETIC, cause, 1D);
    if (scene == null) {
      return;
    }
    Vec3 span = to.position().subtract(from.position());
    int part = scene.part(PackLook.FLIGHT_ENCHANTING, null, Vec3.ZERO, new Vec3(PACK_FLIGHT_SIZE, PACK_FLIGHT_SIZE, PACK_FLIGHT_SIZE), Quat.IDENTITY, 0D);
    scene.show();
    for (int tick = 1; tick <= PACK_FLIGHT_TICKS; tick++) {
      double t = tick / (double) PACK_FLIGHT_TICKS;
      Vec3 at = span.multiply(t).add(0D, Math.sin(Math.PI * t) * lift, 0D);
      double size = PACK_FLIGHT_SIZE * Math.max(0.02D, Math.min(1D, (PACK_FLIGHT_TICKS - tick) / 2D));
      scene.later(tick, () -> scene.move(part, at, new Vec3(size, size, size), 1));
    }
    scene.later(PACK_FLIGHT_TICKS + 1, scene::close);
  }

  /** {@link #packFlight} into the book in {@code slot}. */
  static void packFeed(ContentComponent owner, Loc from, PlayerRef player, int slot, double lift) {
    packFlight(owner, from, bookPoint(player, slot), player, lift);
  }

  /** {@link #packFlight} into the book in {@code hand}. */
  static void packFeed(ContentComponent owner, Loc from, PlayerRef player, Hand hand, double lift) {
    packFeed(owner, from, player, hand == Hand.MAIN_HAND ? player.inventory().heldSlot() : OFF_HAND_SLOT, lift);
  }

  /**
   * Where a melee hit from {@code attacker} landed on {@code victim}, as an offset from the victim's feet: the first
   * point of its box on the attacker's line of sight, else the middle of the box face turned toward the attacker.
   */
  static Vec3 contact(PlayerRef attacker, EntityRef victim) {
    Box box = victim.boundingBox();
    Vec3 feet = victim.location().position();
    Vec3 eye = attacker.eyeLocation().position();
    Vec3 look = attacker.location().direction();
    Vec3 hit = rayHit(box, eye, look);
    if (hit == null) {
      Vec3 centre = box.center();
      Vec3 out = new Vec3(eye.x() - centre.x(), 0D, eye.z() - centre.z());
      double halfX = box.widthX() * 0.5D;
      double halfZ = box.widthZ() * 0.5D;
      double y = box.minY() + box.height() * 0.5D;
      hit = Math.abs(out.x()) * halfZ >= Math.abs(out.z()) * halfX
          ? new Vec3(centre.x() + Math.copySign(halfX, out.x()), y, centre.z())
          : new Vec3(centre.x(), y, centre.z() + Math.copySign(halfZ, out.z()));
    }
    return hit.subtract(feet);
  }

  /** The first point where the ray from {@code from} along {@code direction} enters {@code box}; null for a miss. */
  static @Nullable Vec3 rayHit(Box box, Vec3 from, Vec3 direction) {
    double[] origin = {from.x(), from.y(), from.z()};
    double[] along = {direction.x(), direction.y(), direction.z()};
    double[] low = {box.minX(), box.minY(), box.minZ()};
    double[] high = {box.maxX(), box.maxY(), box.maxZ()};
    double enter = 0D;
    double leave = Double.MAX_VALUE;
    for (int axis = 0; axis < 3; axis++) {
      if (Math.abs(along[axis]) < 1.0E-9D) {
        if (origin[axis] < low[axis] || origin[axis] > high[axis]) {
          return null;
        }
        continue;
      }
      double near = (low[axis] - origin[axis]) / along[axis];
      double far = (high[axis] - origin[axis]) / along[axis];
      enter = Math.max(enter, Math.min(near, far));
      leave = Math.min(leave, Math.max(near, far));
    }
    return enter > leave ? null : from.add(direction.multiply(enter));
  }

  /** The rune colour an enchantment shows in: red edges, blue wards, gold tools, orange fire, violet for the rest. */
  static Rgb runeColor(Id enchantment) {
    String path = enchantment.path();
    if (path.contains("sharpness") || path.contains("smite") || path.contains("bane") || path.contains("power")) {
      return Rgb.of(0xE0404A);
    }
    if (path.contains("protection") || path.equals("thorns") || path.equals("unbreaking")) {
      return Rgb.of(0x5C8DF0);
    }
    if (path.equals("efficiency") || path.equals("fortune") || path.equals("looting")) {
      return Rgb.of(0xF2C14E);
    }
    if (path.contains("fire") || path.equals("flame")) {
      return Rgb.of(0xFF8A2A);
    }
    return Rgb.of(0xB078FF);
  }

  /** A Quick-Click Enchant gesture: an enchanted book on the cursor clicked onto a single item in the inventory. */
  static boolean isBookClick(InventoryClickEvent e) {
    ItemRef current = e.currentItem();
    ItemRef cursor = e.cursor();
    return e.clickedKind() != null
        && e.action() == InventoryAction.SWAP_WITH_CURSOR
        && (e.click() == ClickKind.LEFT || e.click() == ClickKind.RIGHT)
        && (e.slotKind() == SlotKind.CONTAINER || e.slotKind() == SlotKind.ARMOR || e.slotKind() == SlotKind.QUICKBAR)
        && isChargeableBook(cursor) && cursor.amount() == 1
        && ItemKinds.isItem(current);
  }

  /** Enchantment levels kept in one text value, {@code id=level,id=level}. */
  static Map<Id, Integer> readLevels(@Nullable String raw) {
    Map<Id, Integer> levels = new LinkedHashMap<>();
    if (raw == null || raw.isBlank()) {
      return levels;
    }
    for (String part : raw.split(",")) {
      String[] pair = part.split("=", 2);
      if (pair.length == 2) {
        levels.put(Id.parse(pair[0]), Integer.parseInt(pair[1]));
      }
    }
    return levels;
  }

  /** The text value {@link #readLevels} reads back. */
  static String writeLevels(Map<Id, Integer> levels) {
    StringBuilder raw = new StringBuilder();
    levels.forEach((Id id, Integer level) -> {
      if (raw.length() > 0) {
        raw.append(',');
      }
      raw.append(id).append('=').append(level);
    });
    return raw.toString();
  }

  /**
   * Runs {@code commit} next tick when the grind went through ({@link EnchantingGrindstones#ground}) and the grindstone
   * is still the player's open menu. Unlike Grindstone Recovery's own wait it ignores the grindstone cooldown other grind rewards set.
   */
  static void afterGrind(PlayerRef player, EnchantingGrindstones.Pull pull, Runnable commit) {
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && pull.inventory().equals(player.openMenuInventory())
          && EnchantingGrindstones.ground(player, pull)) {
        commit.run();
      }
    }, 1L);
  }

  /**
   * Looting's extra drops: up to {@code looting} rolls, each landing at {@code chance}, add one item rolled from the
   * victim's own loot table, never a copy of what it already drops (chest contents, gear, picked-up items). Farmed
   * mobs and targets the killer may not hurt get none.
   */
  static void lootingDrops(PairAbility<?> owner, PlayerRef killer, LivingRef victim, int looting, double chance,
                           List<ItemRef> drops) {
    if (looting <= 0 || Mutations.farmed(killer, victim) || !owner.canDamageTarget(killer, victim)) {
      return;
    }
    for (int i = 0; i < looting; i++) {
      if (ThreadLocalRandom.current().nextDouble() >= chance) {
        continue;
      }
      List<ItemRef> rolled = HunterBigGameHunter.extraRoll(victim, killer).stream()
          .filter((ItemRef item) -> item != null && !item.isEmpty()).toList();
      if (rolled.isEmpty()) {
        return;
      }
      ItemRef extra = rolled.get(ThreadLocalRandom.current().nextInt(rolled.size())).copy();
      extra.setAmount(1);
      drops.add(extra);
    }
  }

  /** How many items matching {@code match} the player carries. */
  static int count(PlayerRef player, Predicate<ItemRef> match) {
    int found = 0;
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef stack = inventory.item(slot);
      if (ItemKinds.isItem(stack) && match.test(stack)) {
        found += stack.amount();
      }
    }
    return found;
  }

  /** Takes {@code amount} items matching {@code match}; takes nothing and returns false when there are fewer. */
  static boolean take(PlayerRef player, Predicate<ItemRef> match, int amount) {
    if (amount <= 0 || count(player, match) < amount) {
      return false;
    }
    int need = amount;
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size() && need > 0; slot++) {
      ItemRef stack = inventory.item(slot);
      if (!ItemKinds.isItem(stack) || !match.test(stack)) {
        continue;
      }
      int used = Math.min(stack.amount(), need);
      ItemRef remainder = stack.copy();
      remainder.setAmount(stack.amount() - used);
      inventory.setItem(slot, remainder.amount() <= 0 ? null : remainder);
      need -= used;
    }
    return true;
  }

  /** New enchanting table offers, as Offer Reroll gives, with the table cooldown Offer Reroll respects. */
  static void reseed(PlayerRef player, int cooldownTicks) {
    if (!EnchantingCues.rerollOpenTable(player)) {
      player.setEnchantmentSeed(ThreadLocalRandom.current().nextInt());
    }
    player.setCooldown(EnchantingRerolls.ENCHANTING_TABLE, Math.max(1, cooldownTicks));
  }
}
