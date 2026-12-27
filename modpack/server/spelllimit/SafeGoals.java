package jp.taro.spelllimit;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.NoSuchElementException;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;

/**
 * Lets a mob's list of AI goals change while the mob is running through it. Minecraft's own list crashes
 * the server then ("Ticking entity", ConcurrentModificationException in GoalSelector). Skeletons do that:
 * whenever their weapon changes they swap their attack goal, and one that is killed in the middle of its
 * own attack, by thorns for example, drops its weapon right there.
 */
final class SafeGoals {
    private static boolean broken;

    private SafeGoals() {
    }

    /** Runs before the mob's first tick. */
    static void onJoin(EntityJoinLevelEvent event) {
        if (broken || !(event.getLevel() instanceof ServerLevel) || !(event.getEntity() instanceof Mob mob)) {
            return;
        }
        try {
            Field goals = GoalSelector.class.getDeclaredField("f_25345_");
            goals.setAccessible(true);
            protect(goals, mob.f_21345_);
            protect(goals, mob.f_21346_);
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            SpellLimit.LOG.error("Cannot replace the goal list of mobs; thorns may crash the server", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static void protect(Field goals, GoalSelector selector) throws IllegalAccessException {
        Set<WrappedGoal> old = (Set<WrappedGoal>) goals.get(selector);
        // Anything else is another mod's own list; leave that alone.
        if (old.getClass() == LinkedHashSet.class) {
            goals.set(selector, new GoalList(old));
        }
    }

    /**
     * A LinkedHashSet whose iterators keep going when it changes: they skip goals removed since they
     * started and do not see goals added since. Goals are compared by identity there, because swapping
     * wraps the same goal again and the old wrapper, though equal to the new one, must not run any more.
     */
    static final class GoalList extends LinkedHashSet<WrappedGoal> {
        private static final long serialVersionUID = 1L;
        /** The goals in order; never written to once made, null after a change. */
        private transient WrappedGoal[] current;

        GoalList(Collection<WrappedGoal> goals) {
            addAll(goals);
        }

        private WrappedGoal[] current() {
            WrappedGoal[] goals = current;
            if (goals == null) {
                goals = super.toArray(new WrappedGoal[0]);
                current = goals;
            }
            return goals;
        }

        @Override
        public boolean add(WrappedGoal goal) {
            boolean added = super.add(goal);
            if (added) {
                current = null;
            }
            return added;
        }

        @Override
        public boolean remove(Object goal) {
            boolean removed = super.remove(goal);
            if (removed) {
                current = null;
            }
            return removed;
        }

        @Override
        public void clear() {
            super.clear();
            current = null;
        }

        @Override
        public Iterator<WrappedGoal> iterator() {
            WrappedGoal[] goals = current();
            return new Iterator<>() {
                private int index;
                private WrappedGoal next;
                private WrappedGoal last;

                @Override
                public boolean hasNext() {
                    // Checked again on every call: the goal found before may be gone by now.
                    if (next != null && !isIn(next)) {
                        next = null;
                    }
                    while (next == null && index < goals.length) {
                        WrappedGoal goal = goals[index++];
                        if (isIn(goal)) {
                            next = goal;
                        }
                    }
                    return next != null;
                }

                private boolean isIn(WrappedGoal goal) {
                    WrappedGoal[] now = current();
                    if (now == goals) {
                        return true;
                    }
                    for (WrappedGoal other : now) {
                        if (other == goal) {
                            return true;
                        }
                    }
                    return false;
                }

                @Override
                public WrappedGoal next() {
                    if (!hasNext()) {
                        throw new NoSuchElementException();
                    }
                    last = next;
                    next = null;
                    return last;
                }

                @Override
                public void remove() {
                    if (last == null) {
                        throw new IllegalStateException();
                    }
                    if (isIn(last)) {
                        GoalList.this.remove(last);
                    }
                    last = null;
                }
            };
        }
    }
}
