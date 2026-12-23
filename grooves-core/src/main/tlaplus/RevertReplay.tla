---- MODULE RevertReplay ----
EXTENDS Integers, Sequences

\* Checks that replay terminates and preserves the order of active events for
\* one aggregate with up to MaxEvents events, including empty suffixes.
\* Reverts can share a target, target earlier reverts, or cross the cache boundary.
CONSTANT MaxEvents
VARIABLES history, cachedThrough, cachedApplied, replayFrom, reverts, forwards, canceled, applied, done

vars == <<history, cachedThrough, cachedApplied, replayFrom, reverts, forwards, canceled, applied, done>>

\* Event IDs are their 1-based positions. A zero target denotes a normal event.
\* Each revert targets an earlier event.
RECURSIVE Histories(_)
Histories(n) ==
    IF n = 0 THEN {<<>>}
    ELSE UNION {
        {Append(h, target) : target \in 0..(n - 1)} :
        h \in Histories(n - 1)
    }

\* The history defines whether an event is active independently of replay.
\* Any active revert suppresses its target, even when several reverts share it.
RECURSIVE Active(_, _)
Active(h, i) ==
    \A j \in (i + 1)..Len(h) : h[j] = i => ~Active(h, j)

RECURSIVE Ordered(_)
Ordered(ids) ==
    IF ids = {} THEN <<>>
    ELSE LET last == CHOOSE i \in ids : \A j \in ids : j <= i
         IN Append(Ordered(ids \ {last}), last)

Expected(h) == Ordered({i \in DOMAIN h : h[i] = 0 /\ Active(h, i)})

StartReplay(after) ==
    /\ replayFrom' = after
    /\ reverts' = {i \in (after + 1)..Len(history) : history[i] # 0}
    /\ forwards' = {i \in (after + 1)..Len(history) : history[i] = 0}
    /\ canceled' = {}

Init ==
    /\ history \in UNION {Histories(n) : n \in 0..MaxEvents}
    /\ cachedThrough \in 0..Len(history)
    /\ cachedApplied = Expected(SubSeq(history, 1, cachedThrough))
    /\ replayFrom = cachedThrough
    /\ reverts = {i \in (replayFrom + 1)..Len(history) : history[i] # 0}
    /\ forwards = {i \in (replayFrom + 1)..Len(history) : history[i] = 0}
    /\ canceled = {}
    /\ applied = <<>>
    /\ done = FALSE

ResolveRevert ==
    /\ reverts # {}
    /\ LET latest == CHOOSE i \in reverts : \A j \in reverts : j <= i
           target == history[latest]
       IN IF target \in reverts \cup forwards \cup canceled
          THEN /\ reverts' = reverts \ {latest, target}
               /\ forwards' = forwards \ {target}
               /\ canceled' = canceled \cup {target}
               /\ UNCHANGED replayFrom
          ELSE StartReplay(0)
    /\ UNCHANGED <<applied, done>>

Finish ==
    /\ reverts = {}
    /\ applied' = (IF replayFrom = 0 THEN <<>> ELSE cachedApplied) \o Ordered(forwards)
    /\ done' = TRUE
    /\ UNCHANGED <<replayFrom, reverts, forwards, canceled>>

Next ==
    \/ /\ ~done
       /\ (ResolveRevert \/ Finish)
       /\ UNCHANGED <<history, cachedThrough, cachedApplied>>
    \/ /\ done
       /\ UNCHANGED vars

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)

ReplayMatchesHistory == done => applied = Expected(history)
ReplayCompletes == <>done
CanceledEventsStayRemoved == canceled \cap (reverts \cup forwards) = {}

\* Fields exported to the Java conformance test.
BindingTypeOK ==
    /\ history \in Seq(Int)
    /\ cachedThrough \in Int
    /\ cachedApplied \in Seq(Int)
    /\ applied \in Seq(Int)
    /\ done \in BOOLEAN
====
