package cloud.debraighter.conventional.library;

import java.util.List;
import java.util.UUID;

class MemberService {
  private final MemberRepository repository;

  MemberService(MemberRepository repository) {
    this.repository = repository;
  }

  List<Member> list() {
    return repository.findAll();
  }

  Member create(Member member) {
    Member created = member.withId(UUID.randomUUID().toString());
    repository.insert(created);
    return created;
  }

  Member get(String id) {
    return repository.findById(id).orElseThrow(() -> ApiException.notFound(id));
  }

  Member update(String id, Member member) {
    Member updated = member.withId(id);
    if (!repository.update(updated)) throw ApiException.notFound(id);
    return updated;
  }

  void delete(String id) {
    if (!repository.delete(id)) throw ApiException.notFound(id);
  }
}
