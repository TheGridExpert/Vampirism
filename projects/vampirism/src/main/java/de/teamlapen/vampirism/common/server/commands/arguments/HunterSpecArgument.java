package de.teamlapen.vampirism.common.server.commands.arguments;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import de.teamlapen.vampirism.REFERENCE;
import de.teamlapen.vampirism.VampirismMod;
import de.teamlapen.vampirism.api.util.VIdentifier;
import de.teamlapen.vampirism.api.world.entity.hunter.IHunterVariant;
import de.teamlapen.vampirism.common.core.ModRegistries;
import de.teamlapen.vampirism.common.util.supporter.Supporter;
import de.teamlapen.vampirism.common.world.entity.hunter.Hunter;
import de.teamlapen.vampirism.common.world.entity.hunter.HunterClassType;
import de.teamlapen.vampirism.common.world.items.crossbow.QuarrelItem;
import de.teamlapen.vampirism.util.NumericalSort;
import net.minecraft.advancements.criterion.MinMaxBounds;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.IntStream;

public class HunterSpecArgument implements ArgumentType<HunterSpec> {

    public static final int MAX_LEVEL = REFERENCE.HIGHEST_HUNTER_LEVEL + REFERENCE.HIGHEST_HUNTER_LORD;
    public static final int MIN_ADVANCED_LEVEL = REFERENCE.HIGHEST_HUNTER_LEVEL + 1;
    private static final Collection<String> EXAMPLES = List.of("[]", "[class=alchemist,level=8]", "[level=5..10]", "[weapon=vampirism:enhanced_crossbow,quarrel=vampirism:quarrel_garlic]", "[skin=vampirism:hunter5_slim]", "[supporter=cheaterpaul,class=ranged]");

    private static final DynamicCommandExceptionType UNKNOWN_PROPERTY = new DynamicCommandExceptionType(key -> Component.literal("Unknown hunter property '" + key + "'"));
    private static final DynamicCommandExceptionType DUPLICATE_PROPERTY = new DynamicCommandExceptionType(key -> Component.literal("Hunter property '" + key + "' is given twice"));
    private static final DynamicCommandExceptionType UNKNOWN_CLASS = new DynamicCommandExceptionType(name -> Component.literal("Unknown hunter class '" + name + "'"));
    private static final Dynamic2CommandExceptionType LEVEL_OUT_OF_RANGE = new Dynamic2CommandExceptionType((level, max) -> Component.literal("Hunter level must be between 1 and " + max + ", found " + level));
    private static final Dynamic2CommandExceptionType LEVEL_RANGE_SWAPPED = new Dynamic2CommandExceptionType((min, max) -> Component.literal("Hunter level range minimum " + min + " is higher than its maximum " + max));
    private static final DynamicCommandExceptionType UNKNOWN_ITEM = new DynamicCommandExceptionType(id -> Component.literal("Unknown item '" + id + "'"));
    private static final DynamicCommandExceptionType NOT_A_QUARREL = new DynamicCommandExceptionType(id -> Component.literal("'" + id + "' is not a quarrel"));
    private static final SimpleCommandExceptionType ALCHEMIST_WEAPON = new SimpleCommandExceptionType(Component.literal("Alchemist hunters don't carry a main weapon"));
    private static final SimpleCommandExceptionType MELEE_CROSSBOW = new SimpleCommandExceptionType(Component.literal("Melee hunters can't use a crossbow as their weapon"));
    private static final SimpleCommandExceptionType RANGED_WITHOUT_CROSSBOW = new SimpleCommandExceptionType(Component.literal("Ranged hunters need a crossbow as their weapon"));
    private static final SimpleCommandExceptionType QUARREL_NOT_RANGED = new SimpleCommandExceptionType(Component.literal("Only ranged hunters use quarrels"));
    private static final DynamicCommandExceptionType UNKNOWN_SKIN = new DynamicCommandExceptionType(id -> Component.literal("Unknown hunter skin '" + id + "'"));
    private static final DynamicCommandExceptionType UNKNOWN_SUPPORTER = new DynamicCommandExceptionType(name -> Component.literal("Unknown hunter supporter '" + name + "'"));
    private static final DynamicCommandExceptionType SUPPORTER_LEVEL = new DynamicCommandExceptionType(min -> Component.literal("Advanced hunters are level " + min + " or higher"));
    private static final SimpleCommandExceptionType SUPPORTER_SKIN = new SimpleCommandExceptionType(Component.literal("Advanced hunters wear their supporter's skin, 'skin' can't be combined with 'supporter'"));

    private static final Map<String, Property> PROPERTIES = new LinkedHashMap<>();

    static {
        register(new Property("class", (reader, spec) -> spec.hunterClass = readClass(reader),
                builder -> SharedSuggestionProvider.suggest(Arrays.stream(HunterClassType.values()).map(HunterClassType::getSerializedName), builder)));
        register(new Property("level", (reader, spec) -> spec.level = readLevel(reader),
                builder -> SharedSuggestionProvider.suggest(IntStream.rangeClosed(1, MAX_LEVEL).mapToObj(String::valueOf), builder)));
        register(new Property("weapon", (reader, spec) -> spec.weapon = readItem(reader),
                builder -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet(), builder)));
        register(new Property("quarrel", (reader, spec) -> spec.quarrel = readQuarrel(reader),
                builder -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.stream().filter(QuarrelItem.class::isInstance).map(BuiltInRegistries.ITEM::getKey), builder)));
        register(new Property("skin", (reader, spec) -> spec.skin = readSkin(reader), HunterSpecArgument::suggestSkins));
        register(new Property("supporter", (reader, spec) -> spec.supporter = readSupporter(reader), HunterSpecArgument::suggestSupporters));
    }

    public static CompletableFuture<Suggestions> suggestSupporters(SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggest(VampirismMod.services().supporterManager().getHunterPlayers(), builder);
    }

    public static Supporter readSupporter(StringReader reader) throws CommandSyntaxException {
        int start = reader.getCursor();
        String name = reader.readUnquotedString();
        return VampirismMod.services().supporterManager().findHunter(name).orElseThrow(() -> {
            reader.setCursor(start);
            return UNKNOWN_SUPPORTER.createWithContext(reader, name);
        });
    }

    public static CompletableFuture<Suggestions> suggestSkins(SuggestionsBuilder builder) {
        StringRange range = StringRange.between(builder.getStart(), builder.getInput().length());
        List<Identifier> skins = ModRegistries.HUNTER_VARIANT.keySet().stream().sorted(NumericalSort.INSTANCE).toList();
        List<Suggestion> suggestions = new ArrayList<>();
        SharedSuggestionProvider.filterResources(skins, builder.getRemaining().toLowerCase(Locale.ROOT), id -> id, id -> suggestions.add(new Suggestion(range, id.toString())));
        return CompletableFuture.completedFuture(new Suggestions(range, suggestions));
    }

    private static void register(Property property) {
        PROPERTIES.put(property.name(), property);
    }

    public static HunterSpecArgument hunterSpec() {
        return new HunterSpecArgument();
    }

    public static HunterSpec getHunterSpec(CommandContext<CommandSourceStack> context, String name) {
        return context.getArgument(name, HunterSpec.class);
    }

    @Override
    public HunterSpec parse(StringReader reader) throws CommandSyntaxException {
        return new Parser(reader).parse();
    }

    @Override
    public <S> CompletableFuture<Suggestions> listSuggestions(CommandContext<S> context, SuggestionsBuilder builder) {
        StringReader reader = new StringReader(builder.getInput());
        reader.setCursor(builder.getStart());
        Parser parser = new Parser(reader);
        try {
            parser.parse();
        } catch (CommandSyntaxException ignored) {
        }
        return parser.suggestions.apply(builder.createOffset(parser.suggestionStart));
    }

    @Override
    public Collection<String> getExamples() {
        return EXAMPLES;
    }

    private static HunterClassType readClass(StringReader reader) throws CommandSyntaxException {
        int start = reader.getCursor();
        String name = reader.readUnquotedString();
        return Arrays.stream(HunterClassType.values()).filter(type -> type.getSerializedName().equals(name)).findFirst().orElseThrow(() -> {
            reader.setCursor(start);
            return UNKNOWN_CLASS.createWithContext(reader, name);
        });
    }

    private static HunterSpec.LevelRange readLevel(StringReader reader) throws CommandSyntaxException {
        int start = reader.getCursor();
        MinMaxBounds.Ints bounds = MinMaxBounds.Ints.fromReader(reader);
        int min = bounds.min().orElse(1);
        int max = bounds.max().orElse(MAX_LEVEL);
        if (min < 1 || max > MAX_LEVEL) {
            String input = reader.getString().substring(start, reader.getCursor());
            reader.setCursor(start);
            throw LEVEL_OUT_OF_RANGE.createWithContext(reader, input, MAX_LEVEL);
        }
        if (min > max) {
            reader.setCursor(start);
            throw LEVEL_RANGE_SWAPPED.createWithContext(reader, min, max);
        }
        return new HunterSpec.LevelRange(min, max);
    }

    private static Item readItem(StringReader reader) throws CommandSyntaxException {
        int start = reader.getCursor();
        Identifier id = Identifier.read(reader);
        return BuiltInRegistries.ITEM.getOptional(id).orElseThrow(() -> {
            reader.setCursor(start);
            return UNKNOWN_ITEM.createWithContext(reader, id);
        });
    }

    private static Item readQuarrel(StringReader reader) throws CommandSyntaxException {
        int start = reader.getCursor();
        Item item = readItem(reader);
        if (!(item instanceof QuarrelItem)) {
            reader.setCursor(start);
            throw NOT_A_QUARREL.createWithContext(reader, BuiltInRegistries.ITEM.getKey(item));
        }
        return item;
    }

    private static Holder<IHunterVariant> readSkin(StringReader reader) throws CommandSyntaxException {
        int start = reader.getCursor();
        Identifier id = Identifier.read(reader);
        boolean namespaced = reader.getString().substring(start, reader.getCursor()).indexOf(':') >= 0;
        Optional<Holder.Reference<IHunterVariant>> skin = ModRegistries.HUNTER_VARIANT.get(id);
        if (skin.isEmpty() && !namespaced) skin = ModRegistries.HUNTER_VARIANT.get(VIdentifier.mod(id.getPath()));
        if (skin.isEmpty()) {
            reader.setCursor(start);
            throw UNKNOWN_SKIN.createWithContext(reader, id);
        }
        return skin.get();
    }

    @FunctionalInterface
    private interface ValueReader {
        void read(StringReader reader, Spec spec) throws CommandSyntaxException;
    }

    private record Property(String name, ValueReader reader, Function<SuggestionsBuilder, CompletableFuture<Suggestions>> suggestions) {
    }

    private static class Spec {
        private HunterClassType hunterClass;
        private HunterSpec.LevelRange level;
        private Item weapon;
        private Item quarrel;
        private Holder<IHunterVariant> skin;
        private Supporter supporter;

        private HunterSpec build() throws CommandSyntaxException {
            if (this.supporter != null) {
                if (this.skin != null) throw SUPPORTER_SKIN.create();
                if (this.level != null && this.level.max() < MIN_ADVANCED_LEVEL) throw SUPPORTER_LEVEL.create(MIN_ADVANCED_LEVEL);
                if (this.level != null && this.level.min() < MIN_ADVANCED_LEVEL) this.level = new HunterSpec.LevelRange(MIN_ADVANCED_LEVEL, this.level.max());
            }
            Optional<Boolean> crossbow = Optional.ofNullable(this.weapon).map(item -> Hunter.isRangedHunterWeapon(new ItemStack(item)));
            HunterClassType resolvedClass = this.hunterClass;
            if (resolvedClass == null) {
                resolvedClass = crossbow.map(ranged -> ranged ? HunterClassType.RANGED : HunterClassType.MELEE).orElse(this.quarrel != null ? HunterClassType.RANGED : null);
            }
            if (resolvedClass == HunterClassType.ALCHEMIST && this.weapon != null) throw ALCHEMIST_WEAPON.create();
            if (resolvedClass == HunterClassType.MELEE && crossbow.orElse(false)) throw MELEE_CROSSBOW.create();
            if (resolvedClass == HunterClassType.RANGED && !crossbow.orElse(true)) throw RANGED_WITHOUT_CROSSBOW.create();
            if (this.quarrel != null && resolvedClass != HunterClassType.RANGED) throw QUARREL_NOT_RANGED.create();
            return new HunterSpec(Optional.ofNullable(resolvedClass), Optional.ofNullable(this.level), Optional.ofNullable(this.weapon), Optional.ofNullable(this.quarrel), Optional.ofNullable(this.skin), Optional.ofNullable(this.supporter));
        }
    }

    private static class Parser {
        private final StringReader reader;
        private final Spec spec = new Spec();
        private final Set<String> seen = new HashSet<>();
        private Function<SuggestionsBuilder, CompletableFuture<Suggestions>> suggestions = builder -> builder.buildFuture();
        private int suggestionStart;

        private Parser(StringReader reader) {
            this.reader = reader;
        }

        private HunterSpec parse() throws CommandSyntaxException {
            suggest(builder -> SharedSuggestionProvider.suggest(List.of("["), builder));
            this.reader.expect('[');
            this.reader.skipWhitespace();
            suggest(this::suggestPropertiesOrClose);
            while (this.reader.canRead() && this.reader.peek() != ']') {
                readProperty();
                this.reader.skipWhitespace();
                suggest(this::suggestSeparators);
                if (!this.reader.canRead() || this.reader.peek() != ',') break;
                this.reader.skip();
                this.reader.skipWhitespace();
                suggest(this::suggestProperties);
            }
            this.reader.expect(']');
            suggest(SuggestionsBuilder::buildFuture);
            return this.spec.build();
        }

        private void readProperty() throws CommandSyntaxException {
            int start = this.reader.getCursor();
            String key = this.reader.readUnquotedString();
            Property property = PROPERTIES.get(key);
            if (property == null) {
                this.reader.setCursor(start);
                throw UNKNOWN_PROPERTY.createWithContext(this.reader, key);
            }
            if (!this.seen.add(key)) {
                this.reader.setCursor(start);
                throw DUPLICATE_PROPERTY.createWithContext(this.reader, key);
            }
            this.reader.skipWhitespace();
            suggest(builder -> SharedSuggestionProvider.suggest(List.of("="), builder));
            this.reader.expect('=');
            this.reader.skipWhitespace();
            suggest(property.suggestions());
            property.reader().read(this.reader, this.spec);
        }

        private void suggest(Function<SuggestionsBuilder, CompletableFuture<Suggestions>> suggestions) {
            this.suggestions = suggestions;
            this.suggestionStart = this.reader.getCursor();
        }

        private CompletableFuture<Suggestions> suggestProperties(SuggestionsBuilder builder) {
            return SharedSuggestionProvider.suggest(PROPERTIES.keySet().stream().filter(key -> !this.seen.contains(key)).map(key -> key + "="), builder);
        }

        private CompletableFuture<Suggestions> suggestPropertiesOrClose(SuggestionsBuilder builder) {
            if (builder.getRemaining().isEmpty()) builder.suggest("]");
            return suggestProperties(builder);
        }

        private CompletableFuture<Suggestions> suggestSeparators(SuggestionsBuilder builder) {
            return SharedSuggestionProvider.suggest(this.seen.size() < PROPERTIES.size() ? List.of(",", "]") : List.of("]"), builder);
        }
    }
}
