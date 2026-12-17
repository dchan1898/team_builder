interface Props {
  confirmedCount?: number | null;
  capacity: number;
}

export default function StudyParticipation({ confirmedCount, capacity }: Props) {
  return (
    <span className="study-participation">
      {confirmedCount != null ? (
        <>
          <strong>{confirmedCount}명</strong>
          <span> / {capacity}명 참여</span>
        </>
      ) : (
        <span>
          정원 <strong>{capacity}명</strong>
        </span>
      )}
    </span>
  );
}
