package com.dev.lib.jpa.entity;

import com.dev.lib.domain.AggregateRoot;
import com.dev.lib.entity.dsl.DslQuery;
import com.querydsl.core.types.dsl.BooleanExpression;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.NoRepositoryBean;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

@NoRepositoryBean
public interface BaseRepository<T extends JpaEntity> extends CrudRepository<T, Long> {

	default QueryBuilder<T> lockForUpdate() {

		return new QueryBuilder<>(RepositoryUtils.unwrap(this)).lockForUpdate();
	}

	default QueryBuilder<T> lockForShare() {

		return new QueryBuilder<>(RepositoryUtils.unwrap(this)).lockForShare();
	}

	default QueryBuilder<T> withDeleted() {

		return new QueryBuilder<>(RepositoryUtils.unwrap(this)).withDeleted();
	}

	default QueryBuilder<T> onlyDeleted() {

		return new QueryBuilder<>(RepositoryUtils.unwrap(this)).onlyDeleted();
	}

	default PhysicalDeleteRepository<T> physicalDelete() {

		return new PhysicalDeleteRepository<>(RepositoryUtils.unwrap(this));
	}

	<S extends T> @NonNull S save(@NonNull S entity);

	<S extends T> @NonNull List<S> saveAll(@NonNull Iterable<S> entities);

	void delete(@NonNull T entity);

	T ref(Long id);

	default void delete(AggregateRoot root) {

		if (root.getId() == null) {
			return;
		}
		delete(ref(root.getId()));
	}

	Optional<T> load(DslQuery<T> dslQuery, BooleanExpression... expressions);

	default Optional<T> load(BooleanExpression... expressions) {

		return load(null, expressions);
	}

	List<T> loads(DslQuery<T> dslQuery, BooleanExpression... expressions);

	default List<T> loads(BooleanExpression... expressions) {

		return loads(null, expressions);
	}

	Page<T> page(DslQuery<T> dslQuery, BooleanExpression... expressions);

	default long count() {

		return count(null, new BooleanExpression[0]);
	}

	default long count(DslQuery<T> dslQuery) {

		return count(dslQuery, new BooleanExpression[0]);
	}

	long count(DslQuery<T> dslQuery, BooleanExpression... expressions);

	default long count(BooleanExpression... expressions) {

		return count(null, expressions);
	}

	boolean exists(DslQuery<T> dslQuery, BooleanExpression... expressions);

	default boolean exists(BooleanExpression... expressions) {

		return exists(null, expressions);
	}

	Stream<T> stream(DslQuery<T> dslQuery, BooleanExpression... expressions);

	default Stream<T> stream(BooleanExpression... expressions) {

		return stream(null, expressions);
	}

	long delete(DslQuery<T> dslQuery, BooleanExpression... expressions);

	default long delete(BooleanExpression... expressions) {

		return delete(null, expressions);
	}

	Optional<T> loadForUpdate(DslQuery<T> dslQuery, BooleanExpression... expressions);

	default Optional<T> loadForUpdate(BooleanExpression... expressions) {

		return loadForUpdate(null, expressions);
	}

	UpdateBuilder<T> update();

}
