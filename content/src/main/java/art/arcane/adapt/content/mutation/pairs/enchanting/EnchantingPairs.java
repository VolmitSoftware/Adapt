package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;
import art.arcane.adapt.content.mutation.signature.RunedReforge;

/** The abilities of the mutations Enchanting leads. */
public final class EnchantingPairs {
  private EnchantingPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new PairStateCleanup(ShieldFlank::forget, ShieldFlank::clear));
    PairAbility.register(registrar, "enchanting", "crafting", AbilitySlot.FIRST, RunedReforge::new);
    PairAbility.register(registrar, "enchanting", "axes", AbilitySlot.FIRST, SunderRune::new);
    PairAbility.register(registrar, "enchanting", "excavation", AbilitySlot.FIRST, HauntedGraves::new);
    PairAbility.register(registrar, "enchanting", "excavation", AbilitySlot.SECOND, OmniBinding::new);
    PairAbility.register(registrar, "enchanting", "excavation", AbilitySlot.THIRD, EarthenReroll::new);
    PairAbility.register(registrar, "enchanting", "pickaxe", AbilitySlot.FIRST, OreFedEcho::new);
    PairAbility.register(registrar, "enchanting", "pickaxe", AbilitySlot.SECOND, SalvagedEnchant::new);
    PairAbility.register(registrar, "enchanting", "pickaxe", AbilitySlot.THIRD, LapisSeam::new);
    PairAbility.register(registrar, "enchanting", "taming", AbilitySlot.FIRST, CollarBinding::new);
    PairAbility.register(registrar, "enchanting", "taming", AbilitySlot.SECOND, LibraryCat::new);
    PairAbility.register(registrar, "enchanting", "taming", AbilitySlot.THIRD, BredKnowledge::new);
    PairAbility.register(registrar, "enchanting", "agility", AbilitySlot.FIRST, Windcut::new);
    PairAbility.register(registrar, "enchanting", "agility", AbilitySlot.SECOND, UpdraftEdge::new);
    PairAbility.register(registrar, "enchanting", "agility", AbilitySlot.THIRD, BlurWard::new);
    PairAbility.register(registrar, "enchanting", "golemancy", AbilitySlot.FIRST, GolemInscription::new);
    PairAbility.register(registrar, "enchanting", "golemancy", AbilitySlot.SECOND, GolemTooling::new);
    PairAbility.register(registrar, "enchanting", "golemancy", AbilitySlot.THIRD, RuneLink::new);
    PairAbility.register(registrar, "enchanting", "ranged", AbilitySlot.FIRST, BookShot::new);
    PairAbility.register(registrar, "enchanting", "ranged", AbilitySlot.SECOND, DistantMending::new);
    PairAbility.register(registrar, "enchanting", "ranged", AbilitySlot.THIRD, OrbChargedDraw::new);
    PairAbility.register(registrar, "enchanting", "tragoul", AbilitySlot.FIRST, BloodOffer::new);
    PairAbility.register(registrar, "enchanting", "tragoul", AbilitySlot.SECOND, PainedEcho::new);
    PairAbility.register(registrar, "enchanting", "tragoul", AbilitySlot.THIRD, ThornBinding::new);
    PairAbility.register(registrar, "enchanting", "axes", AbilitySlot.SECOND, RunicHurl::new);
    PairAbility.register(registrar, "enchanting", "axes", AbilitySlot.THIRD, RingCount::new);
    PairAbility.register(registrar, "enchanting", "discovery", AbilitySlot.FIRST, RuinTable::new);
    PairAbility.register(registrar, "enchanting", "discovery", AbilitySlot.SECOND, RelicGrind::new);
    PairAbility.register(registrar, "enchanting", "discovery", AbilitySlot.THIRD, SeekingTome::new);
    PairAbility.register(registrar, "enchanting", "herbalism", AbilitySlot.FIRST, VerdantTable::new);
    PairAbility.register(registrar, "enchanting", "herbalism", AbilitySlot.SECOND, FortuneSeeds::new);
    PairAbility.register(registrar, "enchanting", "herbalism", AbilitySlot.THIRD, RootedRunes::new);
    PairAbility.register(registrar, "enchanting", "rift", AbilitySlot.FIRST, RiftRend::new);
    PairAbility.register(registrar, "enchanting", "rift", AbilitySlot.SECOND, SoulboundRift::new);
    PairAbility.register(registrar, "enchanting", "rift", AbilitySlot.THIRD, PearlStrike::new);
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
    PairAbility.register(registrar, "enchanting", "blocking", AbilitySlot.SECOND, Spellguard::new);
    PairAbility.register(registrar, "enchanting", "blocking", AbilitySlot.THIRD, SigilCircle::new);
    PairAbility.register(registrar, "enchanting", "crafting", AbilitySlot.SECOND, MasterworkOffers::new);
    PairAbility.register(registrar, "enchanting", "crafting", AbilitySlot.THIRD, DonorSalvage::new);
    PairAbility.register(registrar, "enchanting", "kinetics", AbilitySlot.FIRST, WeightedBooks::new);
    PairAbility.register(registrar, "enchanting", "kinetics", AbilitySlot.SECOND, GravityWell::new);
    PairAbility.register(registrar, "enchanting", "kinetics", AbilitySlot.THIRD, Joust::new);
    PairAbility.register(registrar, "enchanting", "stealth", AbilitySlot.FIRST, ShadowRune::new);
    PairAbility.register(registrar, "enchanting", "stealth", AbilitySlot.SECOND, HiddenStudy::new);
    PairAbility.register(registrar, "enchanting", "stealth", AbilitySlot.THIRD, ThornedShadow::new);
    PairAbility.register(registrar, "enchanting", "architect", AbilitySlot.FIRST, WardedMasonry::new);
    PairAbility.register(registrar, "enchanting", "architect", AbilitySlot.SECOND, WideScript::new);
    PairAbility.register(registrar, "enchanting", "architect", AbilitySlot.THIRD, SilkenErasure::new);
    PairAbility.register(registrar, "enchanting", "brewing", AbilitySlot.FIRST, AscendantDraught::new);
    PairAbility.register(registrar, "enchanting", "brewing", AbilitySlot.SECOND, CoatedSteel::new);
    PairAbility.register(registrar, "enchanting", "brewing", AbilitySlot.THIRD, RunedSplash::new);
    PairAbility.register(registrar, "enchanting", "chronos", AbilitySlot.FIRST, StasisScript::new);
    PairAbility.register(registrar, "enchanting", "chronos", AbilitySlot.SECOND, ReplayedRunes::new);
    PairAbility.register(registrar, "enchanting", "chronos", AbilitySlot.THIRD, QuickenedEdge::new);
    PairAbility.register(registrar, "enchanting", "nether", AbilitySlot.FIRST, BlackstoneLibrary::new);
    PairAbility.register(registrar, "enchanting", "nether", AbilitySlot.SECOND, FireproofBond::new);
    PairAbility.register(registrar, "enchanting", "nether", AbilitySlot.THIRD, HellfireStudy::new);
    PairAbility.register(registrar, "enchanting", "swords", AbilitySlot.FIRST, BloodInk::new);
    PairAbility.register(registrar, "enchanting", "swords", AbilitySlot.SECOND, HeirloomInk::new);
    PairAbility.register(registrar, "enchanting", "swords", AbilitySlot.THIRD, RuneReader::new);
  }
}
