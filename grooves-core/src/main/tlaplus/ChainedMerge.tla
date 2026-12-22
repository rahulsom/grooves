---- MODULE ChainedMerge ----
EXTENDS Integers, Sequences

\* Start at A with an empty snapshot. A merges into B, then B merges into C.
\* The outgoing and counterpart markers can have different versions.
\* B can acquire A and leave for C at the same timestamp.
\* A counterpart can also be reverted at the same timestamp it was created.
\* An outgoing marker can be reverted just before a later counterpart arrives.
\* A later cutoff can also reveal that an earlier link was undone.
CONSTANT LastVersion
VARIABLES firstMerge, firstCounterpart, secondMerge, secondCounterpart, firstReverted, secondReverted,
          firstOutgoingReverted, secondOutgoingReverted, earlierLinkUndone,
          history, at, followRedirect, aggregates, events, skipped, replayThrough,
          resultAggregate, resultVersion, redirected, applied, deprecated, done

inputs == <<firstMerge, firstCounterpart, secondMerge, secondCounterpart, firstReverted, secondReverted,
            firstOutgoingReverted, secondOutgoingReverted, earlierLinkUndone, history, at, followRedirect>>
replay == <<aggregates, events, skipped, replayThrough>>
vars == <<inputs, replay, resultAggregate, resultVersion, redirected, applied, deprecated, done>>

A == 1
B == 2
C == 3
Id(aggregate, version) == 3 * (version - 1) + aggregate
ALeaves == -4
BAcquires == -3
BLeaves == -2
CAcquires == -1
BReverts == -5
CReverts == -6
ARevertsOutgoing == -7
BRevertsOutgoing == -8
AUndoesFirstLink == -9
BUndoesFirstLink == -10
FirstOutgoingUndoAt == firstCounterpart - 1
SecondOutgoingUndoAt == secondCounterpart - 1
EarlierLinkUndoAt == secondCounterpart - 1
Markers == <<ALeaves, BAcquires, BLeaves, CAcquires>> \o
           (IF firstReverted THEN <<BReverts>> ELSE <<>>) \o
           (IF secondReverted THEN <<CReverts>> ELSE <<>>) \o
           (IF firstOutgoingReverted THEN <<ARevertsOutgoing>> ELSE <<>>) \o
           (IF secondOutgoingReverted THEN <<BRevertsOutgoing>> ELSE <<>>) \o
           (IF earlierLinkUndone THEN <<AUndoesFirstLink, BUndoesFirstLink>> ELSE <<>>)

Version(event) ==
    CASE event = ALeaves -> firstMerge
      [] event \in {BAcquires, BReverts} -> firstCounterpart
      [] event = BLeaves -> secondMerge
      [] event \in {CAcquires, CReverts} -> secondCounterpart
      [] event = ARevertsOutgoing -> FirstOutgoingUndoAt
      [] event = BRevertsOutgoing -> SecondOutgoingUndoAt
      [] event \in {AUndoesFirstLink, BUndoesFirstLink} -> EarlierLinkUndoAt
      [] OTHER -> (event + 2) \div 3

Owner(event) ==
    CASE event \in {ALeaves, ARevertsOutgoing, AUndoesFirstLink} -> A
      [] event \in {BAcquires, BLeaves, BReverts, BRevertsOutgoing, BUndoesFirstLink} -> B
      [] event \in {CAcquires, CReverts} -> C
      [] OTHER -> event - 3 * (Version(event) - 1)

HasMarker(owner, version) ==
    CASE owner = A -> version = firstMerge \/ (firstOutgoingReverted /\ version = FirstOutgoingUndoAt)
                      \/ (earlierLinkUndone /\ version = EarlierLinkUndoAt)
      [] owner = B -> version \in {firstCounterpart, secondMerge}
                      \/ (secondOutgoingReverted /\ version = SecondOutgoingUndoAt)
                      \/ (earlierLinkUndone /\ version = EarlierLinkUndoAt)
      [] OTHER -> version = secondCounterpart

RECURSIVE History(_)
History(through) ==
    IF through = 0 THEN <<>>
    ELSE History(through - 1) \o
         SelectSeq(Markers, LAMBDA e : Version(e) = through) \o
         SelectSeq([owner \in A..C |-> Id(owner, through)],
                   LAMBDA e : ~HasMarker(Owner(e), through))

Read(owners, through) ==
    SelectSeq(history, LAMBDA e : Owner(e) \in owners /\ Version(e) <= through)

Init ==
    /\ firstMerge \in 2..(LastVersion - 2)
    /\ firstCounterpart \in 2..(LastVersion - 2)
    /\ secondMerge \in 3..(LastVersion - 1)
    /\ firstMerge < secondMerge
    /\ firstCounterpart <= secondMerge
    /\ secondCounterpart \in 2..LastVersion
    /\ firstReverted \in BOOLEAN
    /\ secondReverted \in BOOLEAN
    /\ firstOutgoingReverted \in (IF firstMerge < firstCounterpart THEN BOOLEAN ELSE {FALSE})
    /\ secondOutgoingReverted \in (IF secondMerge < secondCounterpart THEN BOOLEAN ELSE {FALSE})
    /\ earlierLinkUndone \in
           (IF firstMerge = 2 /\ firstCounterpart = 3 /\ secondMerge = 4 /\ secondCounterpart = 6
               /\ ~firstReverted /\ ~secondReverted /\ ~firstOutgoingReverted /\ ~secondOutgoingReverted
            THEN BOOLEAN ELSE {FALSE})
    /\ history = History(LastVersion)
    /\ at \in 1..LastVersion
    /\ followRedirect \in BOOLEAN
    /\ aggregates = {A}
    /\ events = Read(aggregates, at)
    /\ skipped = {}
    /\ replayThrough = at
    /\ resultAggregate = A
    /\ resultVersion = 0
    /\ redirected = FALSE
    /\ applied = <<>>
    /\ deprecated = <<>>
    /\ done = FALSE

Has(stream, event) == \E i \in DOMAIN stream : stream[i] = event
Converse(event) == IF event = ALeaves THEN BAcquires ELSE CAcquires
Reverted(stream, event) ==
    \/ event = BAcquires /\ Has(stream, BReverts)
    \/ event = CAcquires /\ Has(stream, CReverts)
    \/ event = ALeaves /\ Has(stream, ARevertsOutgoing)
    \/ event = BLeaves /\ Has(stream, BRevertsOutgoing)
    \/ event = ALeaves /\ Has(stream, AUndoesFirstLink)
    \/ event = BAcquires /\ Has(stream, BUndoesFirstLink)
Pending ==
    {e \in {ALeaves, BLeaves} \ skipped : /\ Has(events, e)
                                         /\ ~Reverted(events, e)
                                         /\ (~Has(events, Converse(e)) \/ Reverted(events, Converse(e)))}

ResolveRedirect ==
    LET cause == CHOOSE e \in Pending : \A other \in Pending : e <= other
        counterpart == Converse(cause)
        destination == Owner(counterpart)
        cutoff == Version(counterpart)
        expanded == aggregates \cup {destination}
        requested == Read(expanded, replayThrough)
        counterpartVisible == Has(requested, counterpart)
        expandedThrough == IF counterpartVisible THEN replayThrough ELSE cutoff
        expandedEvents == IF counterpartVisible THEN requested ELSE Read(expanded, cutoff)
        restart == B \in aggregates /\ expandedThrough > replayThrough /\
                   (Reverted(expandedEvents, ALeaves) \/ Reverted(expandedEvents, BAcquires))
    IN /\ IF followRedirect
          THEN IF Reverted(expandedEvents, cause) \/ Reverted(expandedEvents, counterpart)
               THEN /\ skipped' = skipped \cup {cause}
                    /\ UNCHANGED <<aggregates, events, replayThrough, resultAggregate, resultVersion, redirected, done>>
               ELSE /\ aggregates' = (IF restart THEN {A} ELSE expanded)
                    /\ replayThrough' = expandedThrough
                    /\ events' = (IF restart THEN Read({A}, expandedThrough) ELSE expandedEvents)
                    /\ skipped' = {}
                    /\ resultAggregate' = (IF restart THEN A ELSE destination)
                    /\ UNCHANGED <<resultVersion, redirected, done>>
          ELSE /\ resultVersion' = cutoff
               /\ resultAggregate' = destination
               /\ redirected' = TRUE
               /\ done' = TRUE
               /\ UNCHANGED replay
       /\ UNCHANGED <<applied, deprecated>>

Finish ==
    /\ applied' = SelectSeq(events, LAMBDA e : e > 0)
    /\ deprecated' = LET acquired == SelectSeq(events, LAMBDA e : e \in {BAcquires, CAcquires} /\ ~Reverted(events, e))
                     IN [i \in DOMAIN acquired |-> IF acquired[i] = BAcquires THEN A ELSE B]
    /\ resultVersion' = Version(events[Len(events)])
    /\ done' = TRUE
    /\ UNCHANGED <<replay, resultAggregate, redirected>>

Next ==
    /\ UNCHANGED inputs
    /\ IF done THEN UNCHANGED vars
       ELSE IF Pending # {} THEN ResolveRedirect ELSE Finish

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)
QueryCompletes == <>done

RedirectMatchesFirstMerge ==
    done =>
        /\ redirected = (at >= firstMerge /\ ~followRedirect /\
                         (~firstOutgoingReverted \/ at < FirstOutgoingUndoAt) /\
                         (~earlierLinkUndone \/ at < EarlierLinkUndoAt))
        /\ redirected => /\ resultAggregate = B
                         /\ resultVersion = firstCounterpart
                         /\ applied = <<>>
                         /\ deprecated = <<>>

FirstActive == at >= firstMerge /\ ~firstReverted /\ ~firstOutgoingReverted /\
               (~earlierLinkUndone \/ at < EarlierLinkUndoAt)
FirstThrough == IF FirstActive /\ at < firstCounterpart THEN firstCounterpart ELSE at
DestinationBeforeRestart ==
    IF ~FirstActive THEN A
    ELSE IF FirstThrough < secondMerge \/ secondReverted \/ secondOutgoingReverted THEN B ELSE C
ExpectedThrough == IF DestinationBeforeRestart = C /\ FirstThrough < secondCounterpart
                   THEN secondCounterpart ELSE FirstThrough
ExpectedDestination ==
    IF earlierLinkUndone /\ ExpectedThrough >= EarlierLinkUndoAt THEN A ELSE DestinationBeforeRestart

SnapshotMatchesHistory(through) ==
    /\ resultAggregate = ExpectedDestination
    /\ resultVersion = through
    /\ applied = SelectSeq([e \in 1..(3 * through) |-> e],
                     LAMBDA e : Owner(e) <= ExpectedDestination /\ ~HasMarker(Owner(e), Version(e)))
    /\ deprecated = (CASE ExpectedDestination = A -> <<>>
                        [] ExpectedDestination = B -> <<A>>
                        [] OTHER -> IF firstCounterpart <= secondCounterpart THEN <<A, B>> ELSE <<B, A>>)

SnapshotMatchesCounterpartBoundary ==
    done /\ followRedirect /\ at < ExpectedThrough => SnapshotMatchesHistory(ExpectedThrough)

SnapshotMatchesRequestedVersion ==
    done /\ ~redirected /\ at = ExpectedThrough => SnapshotMatchesHistory(at)

ReplayCutoffDoesNotDecrease == [][replayThrough' >= replayThrough]_vars

BindingTypeOK ==
    /\ firstMerge \in Int
    /\ firstCounterpart \in Int
    /\ secondMerge \in Int
    /\ secondCounterpart \in Int
    /\ firstReverted \in BOOLEAN
    /\ secondReverted \in BOOLEAN
    /\ firstOutgoingReverted \in BOOLEAN
    /\ secondOutgoingReverted \in BOOLEAN
    /\ earlierLinkUndone \in BOOLEAN
    /\ at \in Int
    /\ followRedirect \in BOOLEAN
    /\ resultAggregate \in Int
    /\ resultVersion \in Int
    /\ redirected \in BOOLEAN
    /\ applied \in Seq(Int)
    /\ deprecated \in Seq(Int)
    /\ done \in BOOLEAN
====
