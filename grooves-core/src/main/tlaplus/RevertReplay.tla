---- MODULE RevertReplay ----
EXTENDS Integers, Sequences

\* Checks that replay terminates and preserves the order of active events for
\* one aggregate with up to MaxEvents events and a nonempty suffix after the cache.
\* Reverts can target earlier reverts or force a replay from the start.
CONSTANT MaxEvents
VARIABLES history, cachedThrough, cachedApplied, replayFrom, reverts, forwards, applied, done

vars == <<history, cachedThrough, cachedApplied, replayFrom, reverts, forwards, applied, done>>

\* Event IDs are their 1-based positions. A zero target denotes a normal event.
\* Each revert targets an earlier event, and each event has at most one direct reverter.
RECURSIVE Histories(_)
Histories(n) ==
    IF n = 0 THEN {<<>>}
    ELSE UNION {
        {Append(h, target) : target \in {0} \cup
            ((1..(n - 1)) \ {h[i] : i \in DOMAIN h})} :
        h \in Histories(n - 1)
    }

\* The history defines whether an event is active independently of replay.
\* Each link in the chain of reverts toggles the activity of the previous event.
RECURSIVE Active(_, _)
Active(h, i) ==
    LET reverters == {j \in (i + 1)..Len(h) : h[j] = i}
    IN IF reverters = {}
       THEN TRUE
       ELSE ~Active(h, CHOOSE j \in reverters : TRUE)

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

Init ==
    /\ history \in UNION {Histories(n) : n \in 1..MaxEvents}
    /\ cachedThrough \in 0..(Len(history) - 1)
    /\ cachedApplied = Expected(SubSeq(history, 1, cachedThrough))
    /\ replayFrom = cachedThrough
    /\ reverts = {i \in (replayFrom + 1)..Len(history) : history[i] # 0}
    /\ forwards = {i \in (replayFrom + 1)..Len(history) : history[i] = 0}
    /\ applied = <<>>
    /\ done = FALSE

ResolveRevert ==
    /\ reverts # {}
    /\ LET latest == CHOOSE i \in reverts : \A j \in reverts : j <= i
           target == history[latest]
       IN IF target \in reverts \cup forwards
          THEN /\ reverts' = reverts \ {latest, target}
               /\ forwards' = forwards \ {target}
               /\ UNCHANGED replayFrom
          ELSE StartReplay(0)
    /\ UNCHANGED <<applied, done>>

Finish ==
    /\ reverts = {}
    /\ applied' = (IF replayFrom = 0 THEN <<>> ELSE cachedApplied) \o Ordered(forwards)
    /\ done' = TRUE
    /\ UNCHANGED <<replayFrom, reverts, forwards>>

Next ==
    \/ /\ ~done
       /\ (ResolveRevert \/ Finish)
       /\ UNCHANGED <<history, cachedThrough, cachedApplied>>
    \/ /\ done
       /\ UNCHANGED vars

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)

ReplayMatchesHistory == done => applied = Expected(history)
ReplayCompletes == <>done

\* Fields exported to the Java conformance test.
BindingTypeOK ==
    /\ history \in Seq(Int)
    /\ cachedThrough \in Int
    /\ cachedApplied \in Seq(Int)
    /\ applied \in Seq(Int)
    /\ done \in BOOLEAN
====
