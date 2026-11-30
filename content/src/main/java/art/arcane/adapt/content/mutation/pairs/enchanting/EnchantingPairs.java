package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.RunedReforge;

/** The abilities of the mutations Enchanting leads. */
public final class EnchantingPairs {
  private EnchantingPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "enchanting", "crafting", AbilitySlot.FIRST, RunedReforge::new);
    PairAbility.register(registrar, "enchanting", "axes", AbilitySlot.FIRST, HeartwoodTome::new);
    PairAbility.register(registrar, "enchanting", "excavation", AbilitySlot.FIRST, HauntedGraves::new);
    PairAbility.register(registrar, "enchanting", "excavation", AbilitySlot.SECOND, OmniBinding::new);
    PairAbility.register(registrar, "enchanting", "excavation", AbilitySlot.THIRD, EarthenReroll::new);
    PairAbility.register(registrar, "enchanting", "pickaxe", AbilitySlot.FIRST, OreFedEcho::new);
    PairAbility.register(registrar, "enchanting", "pickaxe", AbilitySlot.SECOND, SalvagedEnchant::new);
    PairAbility.register(registrar, "enchanting", "pickaxe", AbilitySlot.THIRD, LapisSeam::new);
    PairAbility.register(registrar, "enchanting", "taming", AbilitySlot.FIRST, CollarBinding::new);
    PairAbility.register(registrar, "enchanting", "taming", AbilitySlot.SECOND, LibraryCat::new);
    PairAbility.register(registrar, "enchanting", "taming", AbilitySlot.THIRD, BredKnowledge::new);
    PairAbility.register(registrar, "enchanting", "agility", AbilitySlot.FIRST, SprintersOffer::new);
    PairAbility.register(registrar, "enchanting", "agility", AbilitySlot.SECOND, GrindstoneSpring::new);
    PairAbility.register(registrar, "enchanting", "agility", AbilitySlot.THIRD, LightfootBlessing::new);
    PairAbility.register(registrar, "enchanting", "golemancy", AbilitySlot.FIRST, GolemInscription::new);
    PairAbility.register(registrar, "enchanting", "golemancy", AbilitySlot.SECOND, SiphoningGolems::new);
    PairAbility.register(registrar, "enchanting", "golemancy", AbilitySlot.THIRD, CurseSink::new);
    PairAbility.register(registrar, "enchanting", "ranged", AbilitySlot.FIRST, BookShot::new);
    PairAbility.register(registrar, "enchanting", "ranged", AbilitySlot.SECOND, DistantMending::new);
    PairAbility.register(registrar, "enchanting", "ranged", AbilitySlot.THIRD, OrbChargedDraw::new);
    PairAbility.register(registrar, "enchanting", "tragoul", AbilitySlot.FIRST, BloodOffer::new);
    PairAbility.register(registrar, "enchanting", "tragoul", AbilitySlot.SECOND, PainedEcho::new);
    PairAbility.register(registrar, "enchanting", "tragoul", AbilitySlot.THIRD, ThornBinding::new);
    PairAbility.register(registrar, "enchanting", "axes", AbilitySlot.SECOND, TimberReroll::new);
    PairAbility.register(registrar, "enchanting", "axes", AbilitySlot.THIRD, ChoppingBlock::new);
    PairAbility.register(registrar, "enchanting", "discovery", AbilitySlot.FIRST, RuinTable::new);
    PairAbility.register(registrar, "enchanting", "discovery", AbilitySlot.SECOND, RelicGrind::new);
    PairAbility.register(registrar, "enchanting", "discovery", AbilitySlot.THIRD, SeekingTome::new);
    PairAbility.register(registrar, "enchanting", "herbalism", AbilitySlot.FIRST, VerdantTable::new);
    PairAbility.register(registrar, "enchanting", "herbalism", AbilitySlot.SECOND, FortuneSeeds::new);
    PairAbility.register(registrar, "enchanting", "herbalism", AbilitySlot.THIRD, RootedRunes::new);
    PairAbility.register(registrar, "enchanting", "rift", AbilitySlot.FIRST, EnderShelf::new);
    PairAbility.register(registrar, "enchanting", "rift", AbilitySlot.SECOND, SoulboundRift::new);
    PairAbility.register(registrar, "enchanting", "rift", AbilitySlot.THIRD, InkedPearls::new);
    PairAbility.register(registrar, "enchanting", "unarmed", AbilitySlot.FIRST, KnuckleScript::new);
    PairAbility.register(registrar, "enchanting", "unarmed", AbilitySlot.SECOND, ThornyKnuckles::new);
    PairAbility.register(registrar, "enchanting", "unarmed", AbilitySlot.THIRD, HexPunch::new);
    PairAbility.register(registrar, "enchanting", "hunter", AbilitySlot.FIRST, BaneOfTheTrophy::new);
    PairAbility.register(registrar, "enchanting", "hunter", AbilitySlot.SECOND, TrophyReroll::new);
    PairAbility.register(registrar, "enchanting", "hunter", AbilitySlot.THIRD, SiphonFocus::new);
    PairAbility.register(registrar, "enchanting", "seaborne", AbilitySlot.FIRST, DrownedLibrary::new);
    PairAbility.register(registrar, "enchanting", "seaborne", AbilitySlot.SECOND, CatchEcho::new);
    PairAbility.register(registrar, "enchanting", "seaborne", AbilitySlot.THIRD, TideBinding::new);
    PairAbility.register(registrar, "enchanting", "blocking", AbilitySlot.FIRST, RuneShield::new);
    PairAbility.register(registrar, "enchanting", "blocking", AbilitySlot.SECOND, HeldKnowledge::new);
    PairAbility.register(registrar, "enchanting", "blocking", AbilitySlot.THIRD, WardingTome::new);
    PairAbility.register(registrar, "enchanting", "crafting", AbilitySlot.SECOND, MasterworkOffers::new);
    PairAbility.register(registrar, "enchanting", "crafting", AbilitySlot.THIRD, DonorSalvage::new);
    PairAbility.register(registrar, "enchanting", "kinetics", AbilitySlot.FIRST, WeightedBooks::new);
    PairAbility.register(registrar, "enchanting", "kinetics", AbilitySlot.SECOND, HeavyLessons::new);
    PairAbility.register(registrar, "enchanting", "kinetics", AbilitySlot.THIRD, FeatherboundBoots::new);
    PairAbility.register(registrar, "enchanting", "stealth", AbilitySlot.FIRST, ShadowRune::new);
    PairAbility.register(registrar, "enchanting", "stealth", AbilitySlot.SECOND, HiddenStudy::new);
    PairAbility.register(registrar, "enchanting", "stealth", AbilitySlot.THIRD, ThornedShadow::new);
    PairAbility.register(registrar, "enchanting", "architect", AbilitySlot.FIRST, WardedMasonry::new);
    PairAbility.register(registrar, "enchanting", "architect", AbilitySlot.SECOND, BuildersEcho::new);
    PairAbility.register(registrar, "enchanting", "architect", AbilitySlot.THIRD, SwiftLift::new);
    PairAbility.register(registrar, "enchanting", "brewing", AbilitySlot.FIRST, SteepedEnchant::new);
    PairAbility.register(registrar, "enchanting", "brewing", AbilitySlot.SECOND, BrewedInsight::new);
    PairAbility.register(registrar, "enchanting", "brewing", AbilitySlot.THIRD, WitchSiphon::new);
    PairAbility.register(registrar, "enchanting", "chronos", AbilitySlot.FIRST, AgedTomes::new);
    PairAbility.register(registrar, "enchanting", "chronos", AbilitySlot.SECOND, FateGlimpse::new);
    PairAbility.register(registrar, "enchanting", "chronos", AbilitySlot.THIRD, SpentHours::new);
    PairAbility.register(registrar, "enchanting", "nether", AbilitySlot.FIRST, BlackstoneLibrary::new);
    PairAbility.register(registrar, "enchanting", "nether", AbilitySlot.SECOND, FireproofBond::new);
    PairAbility.register(registrar, "enchanting", "nether", AbilitySlot.THIRD, HellfireStudy::new);
    PairAbility.register(registrar, "enchanting", "swords", AbilitySlot.FIRST, BloodInk::new);
    PairAbility.register(registrar, "enchanting", "swords", AbilitySlot.SECOND, HeirloomInk::new);
    PairAbility.register(registrar, "enchanting", "swords", AbilitySlot.THIRD, RuneReader::new);
  }
}
