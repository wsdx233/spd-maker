package dev.spdmaker.api.item;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ItemHandle;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/** A declared alchemy recipe. Dynamic callbacks are given snapshots of the selected ingredients. */
public final class RecipeSpec {
    public static final class Stack {
        public final String id;
        public final int quantity;

        public Stack(String id, int quantity) {
            if (!Names.isQualifiedId(id) || quantity < 1) throw new IllegalArgumentException("Invalid recipe stack: " + id + " x" + quantity);
            this.id = id;
            this.quantity = quantity;
        }
    }

    @FunctionalInterface public interface Brew {
        Stack brew(ActionContext context, List<ItemHandle> ingredients);
    }

    public final List<Stack> inputs;
    public final int energyCost;
    /** Static result or optional preview for a dynamic recipe. */
    public final Stack output;
    public final Predicate<List<ItemHandle>> test;
    public final ToIntFunction<List<ItemHandle>> cost;
    public final Brew brew;

    private RecipeSpec(Builder b) {
        inputs = List.copyOf(b.inputs);
        energyCost = b.energyCost;
        output = b.output;
        test = b.test;
        cost = b.cost;
        brew = b.brew;
        if (inputs.size() > 3 || energyCost < 0 || (inputs.isEmpty() && test == null)
                || (output == null && brew == null)) throw new IllegalArgumentException("Invalid recipe declaration");
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private final List<Stack> inputs = new ArrayList<>();
        private int energyCost;
        private Stack output;
        private Predicate<List<ItemHandle>> test;
        private ToIntFunction<List<ItemHandle>> cost;
        private Brew brew;

        public Builder input(String id, int quantity) { return input(new Stack(id, quantity)); }
        public Builder input(Stack stack) { inputs.add(Objects.requireNonNull(stack)); return this; }
        public Builder inputs(Stack... stacks) { for (Stack stack : stacks) input(stack); return this; }
        public Builder energyCost(int cost) { energyCost = cost; return this; }
        public Builder output(String id, int quantity) { return output(new Stack(id, quantity)); }
        public Builder output(Stack stack) { output = stack; return this; }
        public Builder test(Predicate<List<ItemHandle>> test) { this.test = test; return this; }
        public Builder cost(ToIntFunction<List<ItemHandle>> cost) { this.cost = cost; return this; }
        public Builder brew(Brew brew) { this.brew = brew; return this; }
        public RecipeSpec build() { return new RecipeSpec(this); }
    }
}
