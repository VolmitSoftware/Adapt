package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.brewing.BrewerBoundPotions;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Brewing leading Discovery, third ability: an awkward potion, used on a living creature of a species in your Field
 * Notes, becomes that species' essence, a potion no stand brews. Each creature gives one bottle per wait.
 * An essence takes redstone or glowstone at a stand like any brew.
 */
public final class SpecimenJar extends PairAbility<SpecimenJar.Config> {
  static final DataKey<String> ESSENCE = DataKey.adapt("specimen_essence", DataCodecs.STRING);
  static final DataKey<Boolean> REFINED = DataKey.adapt("specimen_refined", DataCodecs.BOOLEAN);
  static final DataKey<Long> BOTTLED = DataKey.adapt("specimen_bottled", DataCodecs.LONG);
  private static final Id POTION = Id.minecraft("potion");
  private static final Id AWKWARD = Id.minecraft("awkward");
  private static final Id WATER = Id.minecraft("water");
  private static final Id REDSTONE = Id.minecraft("redstone");
  private static final Id GLOWSTONE = Id.minecraft("glowstone_dust");
  private static final Id BOTTLE_FILL = Id.minecraft("item.bottle.fill");

  public SpecimenJar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("axolotl_bucket"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(Math.min(getConfig().essences.length, byLevel(getConfig().speciesByLevel, level))), 1);
    statLore(v, Format.duration(getConfig().perCreatureMillis, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !(e.clicked() instanceof LivingRef creature) || creature instanceof PlayerRef
        || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef held = player.inventory().hand(e.hand());
    if (!awkward(held) || essence(creature.type(), getActiveLevel(player)) == null
        || !DiscoveryFieldNotes.studied(player, creature.type())) {
      return;
    }
    if (fire(player, creature, creature.location(), Mutations.farmed(player, creature), new Use(creature, e.hand()))) {
      e.setCancelled(true);
    }
  }

  /** An essence takes redstone (longer) or glowstone (stronger) once; any other ingredient leaves it as it was. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BrewEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Id ingredient = e.ingredient().type();
    List<ItemRef> inputs = e.potions();
    List<ItemRef> results = e.results();
    for (int slot = 0; slot < inputs.size() && slot < results.size(); slot++) {
      ItemRef input = inputs.get(slot);
      ItemRef result = results.get(slot);
      if (input == null || input.isEmpty() || !input.data().has(ESSENCE) || result == null || result.isEmpty()) {
        continue;
      }
      boolean refine = !input.data().getOrDefault(REFINED, false) && (REDSTONE.equals(ingredient) || GLOWSTONE.equals(ingredient));
      if (!refine) {
        results.set(slot, input.copy());
        continue;
      }
      boolean longer = REDSTONE.equals(ingredient);
      List<EffectInstance> refined = new ArrayList<>();
      for (EffectInstance effect : input.potionContents().map(PotionContents::customEffects).orElse(List.of())) {
        double length = longer ? getConfig().redstoneLength : getConfig().glowstoneLength;
        refined.add(EffectInstance.of(effect.type(), (int) Math.round(effect.durationTicks() * length),
            longer ? effect.amplifier() : effect.amplifier() + 1).withParticles(effect.particles()));
      }
      PotionContents contents = result.potionContents().orElse(PotionContents.of(WATER));
      result.setPotionContents(contents.withCustomEffects(refined));
      result.data().set(REFINED, true);
      results.set(slot, result);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Use bottling = context(Use.class);
    if (bottling == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef creature = bottling.creature();
    long now = AdaptApi.clock().millis();
    Long last = creature.data().get(BOTTLED);
    Essence essence = essence(creature.type(), use.level());
    ItemRef held = player.inventory().hand(bottling.hand());
    if (essence == null || !creature.isValid() || creature.isDead() || !awkward(held)
        || (last != null && now - last < getConfig().perCreatureMillis) || !canInteract(player, creature.location())) {
      return Outcome.MISSED;
    }
    creature.data().set(BOTTLED, now);
    boolean splash = use.level() >= getConfig().splashFromLevel && player.isSneaking();
    ItemRef bottle = bottle(player, creature.type(), essence, splash);
    if (held.amount() > 1) {
      held.setAmount(held.amount() - 1);
      player.inventory().setHand(bottling.hand(), held);
      for (ItemRef left : player.inventory().addItem(bottle)) {
        player.world().dropItem(player.location().position(), left);
      }
    } else {
      player.inventory().setHand(bottling.hand(), bottle);
    }
    Rgb color = BrewFx.color(essence.effects());
    Loc chest = creature.location().add(0D, creature.height() * 0.6D, 0D);
    Brews.fly(bottle, chest, player);
    Loc hand = FxAnchors.hand(player, bottling.hand());
    Vec3 from = chest.position();
    cue(hand, new FxCue(BrewingDeclarations.Cues.SPECIMEN_JAR, FxArgs.builder().vector("from", from).color("color", color).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          Vec3 along = from.subtract(hand.position());
          fallback.line(BrewFx.swirl(color), along.x(), along.y(), along.z(), 8)
              .sound(BOTTLE_FILL, 0.6F, 1.0F)
              .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.4F);
        });
    return Outcome.QUIET;
  }

  /**
   * A drinkable potion of the vanilla awkward base with nothing added. Brews.stamp writes no brewer onto a potion
   * without effects, so an awkward potion carries no stamp to check; it only comes out of a brewing stand all the same.
   */
  private static boolean awkward(@Nullable ItemRef item) {
    if (item == null || item.isEmpty() || !POTION.equals(item.type())) {
      return false;
    }
    PotionContents contents = item.potionContents().orElse(null);
    return contents != null && AWKWARD.equals(contents.potion()) && contents.customEffects().isEmpty();
  }

  /** The essence of {@code species} if the level unlocks it; the table's order is the unlock order. */
  private @Nullable Essence essence(Id species, int level) {
    String[] table = getConfig().essences;
    int unlocked = Math.min(table.length, byLevel(getConfig().speciesByLevel, level));
    for (int index = 0; index < unlocked; index++) {
      Essence essence = Essence.parse(table[index], getConfig().lengthTicks);
      if (essence != null && essence.species().equals(species)) {
        return essence;
      }
    }
    return null;
  }

  private ItemRef bottle(PlayerRef player, Id species, Essence essence, boolean splash) {
    Potions.Builder builder = Potions.of(splash ? Potions.Type.SPLASH : Potions.Type.REGULAR).setBaseType(WATER)
        .setColor(BrewFx.color(essence.effects()));
    for (EffectInstance effect : essence.effects()) {
      builder.addEffect(effect.withParticles(true));
    }
    ItemRef bottle = builder.build();
    bottle.setDisplayName(TextFormat.WHITE + Text.key(PairMessages.signatureKey(getSlot()) + ".essence")
        .with("species", Format.capitalizeWords(species.path().replace('_', ' '))).resolve(player));
    bottle.data().set(ESSENCE, species.toString());
    Brews.stamp(bottle, player.uuid());
    BrewerBoundPotions.bind(bottle, player.uuid());
    return bottle;
  }

  private record Use(LivingRef creature, Hand hand) {
  }

  /** One table row, {@code species=effect:amplifier,effect:amplifier}. */
  private record Essence(Id species, List<EffectInstance> effects) {
    static @Nullable Essence parse(String row, int ticks) {
      int split = row.indexOf('=');
      Id species = split <= 0 ? null : Id.tryParse(row.substring(0, split).trim());
      if (species == null) {
        return null;
      }
      List<EffectInstance> effects = new ArrayList<>();
      for (String part : row.substring(split + 1).split(",")) {
        int colon = part.lastIndexOf(':');
        Id effect = Id.tryParse((colon < 0 ? part : part.substring(0, colon)).trim());
        int amplifier = colon < 0 ? 0 : parseAmplifier(part.substring(colon + 1));
        if (effect != null && amplifier >= 0) {
          effects.add(EffectInstance.of(effect, ticks, amplifier));
        }
      }
      return effects.isEmpty() ? null : new Essence(species, effects);
    }

    private static int parseAmplifier(String text) {
      try {
        return Integer.parseInt(text.trim());
      } catch (NumberFormatException malformed) {
        return -1;
      }
    }
  }

  @ConfigDescription("An awkward potion used on a creature you have studied bottles its essence.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Essence table in unlock order, one species per row as species=effect:amplifier, more effects after commas.", impact = "Add, remove or reorder rows to change what can be bottled and when.")
    String[] essences = {
        "minecraft:iron_golem=minecraft:resistance:0",
        "minecraft:dolphin=minecraft:dolphins_grace:0",
        "minecraft:allay=minecraft:haste:0",
        "minecraft:horse=minecraft:speed:1",
        "minecraft:axolotl=minecraft:regeneration:1",
        "minecraft:turtle=minecraft:water_breathing:0,minecraft:resistance:0",
        "minecraft:sniffer=minecraft:luck:0",
        "minecraft:breeze=minecraft:jump_boost:2",
        "minecraft:strider=minecraft:fire_resistance:0",
        "minecraft:glow_squid=minecraft:night_vision:0",
        "minecraft:bee=minecraft:regeneration:0",
        "minecraft:phantom=minecraft:slow_falling:0",
        "minecraft:wandering_trader=minecraft:invisibility:0"};
    @ConfigDoc(value = "How many rows of the essence table are unlocked at levels 1, 2 and 3.", impact = "Higher values open more species sooner.")
    int[] speciesByLevel = {5, 9, 13};
    @ConfigDoc(value = "Length of every essence effect, in ticks.", impact = "Higher values make each bottle last longer.")
    int lengthTicks = 9600;
    @ConfigDoc(value = "How long one creature waits before it can be bottled again, in milliseconds.", impact = "Lower values let one creature fill more bottles.")
    long perCreatureMillis = 600_000L;
    @ConfigDoc(value = "Level from which sneaking while bottling makes a splash essence.", impact = "Lower values give splash essences sooner.")
    int splashFromLevel = 3;
    @ConfigDoc(value = "How much longer redstone at a stand makes an essence.", impact = "Higher values make extended essences last longer.")
    double redstoneLength = 2.0D;
    @ConfigDoc(value = "Share of its length an essence keeps when glowstone at a stand raises its level.", impact = "Higher values keep stronger essences longer.")
    double glowstoneLength = 0.5D;
  }
}
