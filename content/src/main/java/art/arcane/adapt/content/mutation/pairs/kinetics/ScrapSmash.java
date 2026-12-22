package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Kinetics leading Crafting, first ability: a landed mace smash knocks armor off every mob in its reach and breaks each
 * piece down into part of its materials, as Deconstruction would. Mobs only; gear a mob picked up or was handed, and
 * everything on a farmed mob, comes off but gives nothing.
 */
public final class ScrapSmash extends PairAbility<ScrapSmash.Config> {
  static final Id CUE = Id.adapt("kinetics/scrap_smash");
  /** Most material first, so one piece taken is the one worth most. */
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD, EquipmentSlot.FEET};

  public ScrapSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shears"));
    requires(CraftingDeconstruction.ID);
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
    statLore(v, pieceText(byLevel(getConfig().piecesByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
    statLore(v, "Mobs only", 3);
  }

  private static String pieceText(int pieces) {
    return pieces >= ARMOR.length ? "all" : Integer.toString(pieces);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, null, e.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    CraftingDeconstruction deconstruction = PairAbility.owned(CraftingDeconstruction.ID, CraftingDeconstruction.class);
    if (deconstruction == null) {
      return Outcome.MISSED;
    }
    double reach = KineticsWindburst.smashRadius(p);
    int pieces = byLevel(c.piecesByLevel, use.level());
    double share = byLevel(c.shareByLevel, use.level());
    int cues = 0;
    int stripped = 0;
    for (LivingRef foe : KineticsKit.foes(this, p, use.center(), reach > 0D ? reach : c.defaultRadius, KineticsKit.MAX_CREATURES)) {
      if (foe instanceof PlayerRef || !TargetRules.harmable(this, p, foe)) {
        continue;
      }
      int took = strip(p, foe, pieces, share, deconstruction, cues < c.maxCues, cues == 0);
      if (took > 0) {
        stripped += took;
        cues++;
      }
    }
    return stripped > 0 ? Outcome.QUIET : Outcome.MISSED;
  }

  /** Takes up to {@code pieces} armor pieces off {@code foe}; returns how many came off. */
  private int strip(PlayerRef p, LivingRef foe, int pieces, double share, CraftingDeconstruction deconstruction,
                    boolean show, boolean voiced) {
    List<EquipmentSlot> worn = new ArrayList<>();
    for (EquipmentSlot slot : ARMOR) {
      if (Armor.is(foe.equipment(slot))) {
        worn.add(slot);
      }
    }
    int count = Math.min(pieces, worn.size());
    boolean yields = !Mutations.farmed(p, foe);
    ItemRef first = null;
    for (int index = 0; index < count; index++) {
      EquipmentSlot slot = worn.get(index);
      ItemRef piece = foe.equipment(slot);
      float dropChance = foe.equipmentDropChance(slot);
      foe.setEquipment(slot, AdaptApi.platform().host().items().empty());
      if (yields && dropChance > 0F && dropChance <= 1F) {
        scrap(foe, deconstruction.getDeconstructionOfferings(piece), share);
      }
      first = first == null ? piece : first;
    }
    if (count > 0 && show) {
      cue(p, foe, first, voiced);
    }
    return count;
  }

  /** Drops {@code share} of what the piece breaks into, the fraction of a part rounded by chance. */
  private static void scrap(LivingRef foe, List<ItemRef> parts, double share) {
    Vec3 at = foe.location().add(0D, foe.height() * 0.5D, 0D).position();
    for (ItemRef part : parts) {
      double exact = part.amount() * share;
      int amount = (int) Math.floor(exact);
      if (ThreadLocalRandom.current().nextDouble() < exact - amount) {
        amount++;
      }
      if (amount > 0) {
        foe.world().dropItemNaturally(at, part.copyWithAmount(amount));
      }
    }
  }

  private void cue(PlayerRef p, LivingRef foe, ItemRef piece, boolean voiced) {
    Loc middle = foe.location().add(0D, foe.height() * 0.5D, 0D);
    if (ThrownPort.current().available()) {
      ThrownPort.current().throwItem(foe, piece, middle, foe.location().direction().multiply(-0.25D).withY(0.45D),
          ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM).spin(30D).gravity(0.06D).lifetimeTicks(16).build());
    }
    cue(middle, new FxCue(CUE, KineticsKit.args(this).id("piece", piece.type())
            .vector("direction", foe.location().direction().withY(0D)).flag("voice", voiced).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          fx.particle(Particles.itemCrack(piece), 6, 0D, 0D, 0D, 0.3D, 0.1D).burst(Particles.CRIT, 4, 0.4D);
          if (voiced) {
            fx.sound(Sounds.ENTITY_ITEM_BREAK, 0.7F, 0.8F).sound(Sounds.ITEM_ARMOR_EQUIP_IRON, 0.5F, 0.6F);
          }
        });
  }

  @ConfigDescription("A landed mace smash strips armor from every mob in its reach and breaks each piece into part of its materials.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor pieces stripped from each mob at levels 1, 2 and 3; 4 or more is all of them.", impact = "Higher values strip more of each mob's armor.")
    int[] piecesByLevel = {1, 2, 4};
    @ConfigDoc(value = "Share of each piece's Deconstruction materials dropped at levels 1, 2 and 3.", impact = "Higher values give back more materials.")
    double[] shareByLevel = {0.25D, 0.4D, 0.5D};
    @ConfigDoc(value = "Reach of the strip in blocks when the player has neither Comet nor Windburst smash radius.", impact = "Higher values strip mobs farther from the smash.")
    double defaultRadius = 3D;
    @ConfigDoc(value = "Most mobs that show the strip effect for one smash.", impact = "Higher values draw more pieces flying in a crowd.")
    int maxCues = 6;
  }
}
