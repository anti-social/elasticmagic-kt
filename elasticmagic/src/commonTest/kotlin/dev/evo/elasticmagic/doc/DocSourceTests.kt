package dev.evo.elasticmagic.doc

import dev.evo.elasticmagic.BaseTest
import dev.evo.elasticmagic.types.Join
import dev.evo.elasticmagic.types.RequiredListType
import dev.evo.elasticmagic.types.SourceType

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf

import kotlin.test.Test

class DocSourceTests : BaseTest() {
    object OrderDoc : Document() {
        class UserOpinionDoc(field: DocSourceField) : SubDocument(field) {
            val rating by float("rank")
        }

        class UserDoc(field: DocSourceField) : SubDocument(field) {
            val id by int()
            val opinion by obj(::UserOpinionDoc)
        }

        val id by long()
        val status by int()
        val total by float()
        val user by obj(::UserDoc)
    }

    @Test
    @Suppress("NAME_SHADOWING")
    fun dynDocSource() {
        // TODO: Split into multiple test cases
        val order = DynDocSource()
        order.toSource() shouldContainExactly emptyMap()

        order["id"] = 1L
        order.toSource() shouldContainExactly mapOf("id" to 1L)
        order["id"] shouldBe 1L

        order[OrderDoc.id] = 2L
        order[OrderDoc.status] = 0
        order.toSource() shouldContainExactly mapOf<String, Any>(
            "id" to 2L,
            "status" to 0,
        )

        order[OrderDoc.user.id] = 111
        order.toSource() shouldContainExactly mapOf(
            "id" to 2L,
            "status" to 0,
            "user" to mapOf(
                "id" to 111
            )
        )
        val user = order[OrderDoc.user]
        val userId = user?.get(OrderDoc.user.id)
        userId shouldBe 111

        order.fromSource(mapOf(
            "id" to 3L,
            "status" to 0,
            "total" to 9.99,
            "user" to mapOf(
                "id" to 123,
                "opinion" to mapOf(
                    "rank" to 50
                )
            )
        ))
        order[OrderDoc.id] shouldBe 3L
        order["id"] shouldBe 3L
        order[OrderDoc.status] shouldBe 0
        order["status"] shouldBe 0
        order[OrderDoc.total] shouldBe 9.99F
        order["total"] shouldBe 9.99
        order[OrderDoc.user.id] shouldBe 123
        order["user.id"] shouldBe 123
        order[OrderDoc.user].let { user ->
            user.shouldNotBeNull()
            user[OrderDoc.user.id] shouldBe 123
            user["id"] shouldBe 123
            user[OrderDoc.user.opinion].let { opinion ->
                opinion.shouldNotBeNull()
                opinion[OrderDoc.user.opinion.rating] shouldBe 50.0F
                opinion["rank"] shouldBe 50
            }
        }
        order[OrderDoc.user.opinion.rating] shouldBe 50.0F
        order["user.opinion.rank"] shouldBe 50
        order.toSource() shouldContainExactly mapOf(
            "id" to 3L,
            "status" to 0,
            "total" to 9.99,
            "user" to mapOf(
                "id" to 123,
                "opinion" to mapOf(
                    "rank" to 50
                )
            )
        )

        order.fromSource(mapOf("status" to listOf(0, 1)))
        order[OrderDoc.status.list()] shouldBe listOf(0, 1)
        order.toSource() shouldBe mapOf("status" to listOf(0, 1))

        order.fromSource(mapOf("status" to listOf(null, 0, 1)))
        order[OrderDoc.status.list()] shouldBe listOf(null, 0, 1)
        order.toSource() shouldBe mapOf("status" to listOf(null, 0, 1))

        order.fromSource(mapOf("status" to 0))
        order[OrderDoc.status.list()] shouldBe listOf(0)
        order.toSource() shouldBe mapOf("status" to 0)

        order.fromSource(mapOf("user" to listOf(mapOf("id" to 111), mapOf("id" to 222))))
        order[OrderDoc.user.list()].let { users ->
            users.shouldNotBeNull()
            users[0].shouldNotBeNull()[OrderDoc.user.id] shouldBe 111
            users[1].shouldNotBeNull()[OrderDoc.user.id] shouldBe 222
        }
        order.toSource() shouldBe mapOf("user" to listOf(mapOf("id" to 111), mapOf("id" to 222)))

        DynDocSource {
            val user = DynDocSource()
            it[OrderDoc.user] = user
            it.toSource() shouldContainExactly mapOf("user" to emptyMap<String, Any>())

            user[OrderDoc.user.id] = 321
            it.toSource() shouldContainExactly mapOf("user" to mapOf("id" to 321))

            shouldThrow<IllegalArgumentException> {
                it[OrderDoc.user.opinion] = user
                Unit
            }

            it[OrderDoc.user.opinion].shouldBeNull()
        }

        DynDocSource {
            it[OrderDoc.id] = 1L
            it[OrderDoc.user] = DynDocSource {
                it[OrderDoc.user.id] = 111
                it[OrderDoc.user.opinion] = DynDocSource {
                    it[OrderDoc.user.opinion.rating] = 99F
                }
            }

            it["id"] shouldBe 1L
            it["user.id"] shouldBe 111
            it["user"].let { user ->
                user.shouldBeInstanceOf<DynDocSource>()["id"] shouldBe 111
            }

            it.toSource() shouldContainExactly mapOf(
                "id" to 1L,
                "user" to mapOf(
                    "id" to 111,
                    "opinion" to mapOf(
                        "rank" to 99F
                    )
                )
            )
        }

        DynDocSource {
            it[OrderDoc.id] = 2L

            // here opinion and user doc sources have not prefix yet
            val newOpinion = DynDocSource {
                it[OrderDoc.user.opinion.rating] = 89.9F
            }
            newOpinion.toSource() shouldContainExactly mapOf(
                "user" to mapOf(
                    "opinion" to mapOf("rank" to 89.9F)
                )
            )
            val newUser = DynDocSource {
                it[OrderDoc.user.id] = 222
            }
            newUser.toSource() shouldContainExactly mapOf("user" to mapOf("id" to 222))

            // opinion should be stripped
            newUser[OrderDoc.user.opinion] = newOpinion
            newOpinion.toSource() shouldContainExactly mapOf("rank" to 89.9F)
            newUser.toSource() shouldContainExactly mapOf(
                "user" to mapOf(
                    "id" to 222,
                    "opinion" to mapOf("rank" to 89.9F)
                )
            )

            // and user also should be stripped
            it[OrderDoc.user] = newUser
            newUser.toSource() shouldContainExactly mapOf(
                "id" to 222,
                "opinion" to mapOf("rank" to 89.9F)
            )
            it.toSource() shouldContainExactly mapOf(
                "id" to 2L,
                "user" to mapOf(
                    "id" to 222,
                    "opinion" to mapOf("rank" to 89.9F)
                )
            )
        }
    }

    @Test
    fun fastSource() {
        class User : BaseDocSource() {
            var id: Int? = null

            override fun toSource(): Map<String, Any?> {
                return mapOf(
                    "id" to id,
                )
            }

            override fun fromSource(rawSource: RawSource) {
                id = rawSource["id"]?.let(OrderDoc.user.id.getFieldType()::deserialize)
            }
        }

        class Order(
            var id: Long? = null,
            var statuses: List<Int>? = null,
            var total: Float? = null,
            var user: User? = null,
        ) : BaseDocSource() {
            override fun toSource(): Map<String, Any?> {
                return mapOf(
                    "id" to id,
                    "status" to statuses,
                    "total" to total,
                    "user" to user?.toSource(),
                )
            }

            override fun fromSource(rawSource: RawSource) {
                id = rawSource["id"]
                    ?.let(OrderDoc.id.getFieldType()::deserialize)
                statuses = rawSource["status"]
                    ?.let(RequiredListType(OrderDoc.status.getFieldType())::deserialize)
                total = rawSource["total"]
                    ?.let(OrderDoc.total.getFieldType()::deserialize)
                user = rawSource["user"]
                    ?.let(SourceType(OrderDoc.user.getFieldType(), ::User)::deserialize)
            }
        }

        val order = Order()
        order.fromSource(
            mapOf(
                "id" to 1,
                "status" to 0,
                "total" to 10,
                "user" to mapOf(
                    "id" to 2
                )
            )
        )
        order.id shouldBe 1
        order.statuses shouldBe listOf(0)
        order.total shouldBe 10.0F
        order.user?.id shouldBe 2
    }

    @Test
    fun sourceInheritance() {
        open class IdOrderDocSource : DocSource() {
            var id by OrderDoc.id.required()
        }

        class FullOrderDocSource : IdOrderDocSource() {
            var status by OrderDoc.status
            var total by OrderDoc.total
        }

        val minOrder = IdOrderDocSource()
        shouldThrow<IllegalStateException> {
            minOrder.toSource()
        }

        val fullOrder = FullOrderDocSource()
        shouldThrow<IllegalStateException> {
            fullOrder.toSource() shouldContainExactly emptyMap()
        }

        shouldThrow<IllegalStateException> {
            fullOrder.fromSource(emptySource())
        }

        fullOrder.fromSource(mapOf("id" to 1))
        fullOrder.id shouldBe 1
        fullOrder.status.shouldBeNull()
        fullOrder.total.shouldBeNull()
        fullOrder.toSource() shouldContainExactly mapOf("id" to 1L)

        fullOrder.fromSource(mapOf("id" to 2, "status" to 0))
        fullOrder.id shouldBe 2
        fullOrder.status shouldBe 0
        fullOrder.total.shouldBeNull()
        fullOrder.toSource() shouldContainExactly mapOf<String, Any?>("id" to 2L, "status" to 0)

        fullOrder.fromSource(mapOf("id" to 3, "total" to 9.99))
        fullOrder.id shouldBe 3
        fullOrder.status.shouldBeNull()
        fullOrder.total shouldBe 9.99F
        fullOrder.toSource() shouldContainExactly mapOf("id" to 3L, "total" to 9.99F)
    }

    @Test
    fun ignoreExtraFields() {
        class OrderDocSource : DocSource() {
            var status by OrderDoc.status
        }

        val order = OrderDocSource()
        order.fromSource(mapOf("status" to 0, "id" to 1))
        order.status shouldBe 0
        order.toSource() shouldContainExactly mapOf("status" to 0)
    }

    @Test
    fun optionalValue() {
        class OrderDocSource : DocSource() {
            var status by OrderDoc.status
        }

        val order = OrderDocSource()
        order.status.shouldBeNull()
        order.toSource() shouldContainExactly emptyMap()

        order.fromSource(mapOf("status" to null))
        order.status.shouldBeNull()
        order.toSource() shouldContainExactly mapOf("status"  to null)

        order.fromSource(mapOf("status" to 0))
        order.status shouldBe 0
        order.toSource() shouldContainExactly mapOf("status" to 0)

        order.status = 1
        order.status shouldBe 1
        order.toSource() shouldContainExactly mapOf("status" to 1)

        order.status = null
        order.status.shouldBeNull()
        order.toSource() shouldContainExactly mapOf("status" to null)
    }

    @Test
    fun requiredValue() {
        class OrderDocSource : DocSource() {
            var status by OrderDoc.status.required()
        }

        shouldThrow<IllegalStateException> {
            OrderDocSource().fromSource(emptySource())
        }

        shouldThrow<IllegalArgumentException> {
            OrderDocSource().fromSource(mapOf("status" to null))
        }

        val order = OrderDocSource()
        shouldThrow<IllegalStateException> {
            order.toSource()
        }

        order.fromSource(mapOf("status" to 0))
        order.status shouldBe 0
        order.toSource() shouldContainExactly mapOf("status" to 0)

        order.status = 1
        order.status shouldBe 1
        order.toSource() shouldContainExactly mapOf("status" to 1)
    }

    @Test
    fun optionalListOfOptionalValues() {
        class OrderDocSource : DocSource() {
            var status by OrderDoc.status.list()
        }

        val order = OrderDocSource()
        order.status.shouldBeNull()
        order.toSource() shouldContainExactly emptyMap()

        order.fromSource(mapOf("status" to null))
        order.status.shouldBeNull()
        order.toSource() shouldContainExactly mapOf("status" to null)

        order.fromSource(mapOf("status" to 1))
        order.status shouldBe listOf(1)
        order.toSource() shouldContainExactly mapOf("status" to listOf(1))

        order.status.shouldNotBeNull().add(null)
        order.toSource() shouldContainExactly mapOf("status" to listOf(1, null))

        order.status = emptyList<Int?>().toMutableList()
        order.status shouldBe emptyList()
        order.toSource() shouldContainExactly mapOf("status" to emptyList<Nothing>())

        order.status = mutableListOf(1, 2, null)
        order.status shouldBe listOf(1, 2, null)
        order.toSource() shouldContainExactly mapOf("status" to listOf(1, 2, null))

        order.fromSource(mapOf("status" to listOf(null)))
        order.status shouldBe listOf(null)
        order.toSource() shouldContainExactly mapOf("status" to listOf(null))
    }

    @Test
    fun optionalListOfRequiredValues() {
        class OrderDocSource : DocSource() {
            var status by OrderDoc.status.required().list()
        }

        val order = OrderDocSource()
        order.status.shouldBeNull()
        order.toSource() shouldContainExactly emptyMap()

        order.fromSource(mapOf("status" to null))
        order.status.shouldBeNull()
        order.toSource() shouldContainExactly mapOf("status" to null)

        order.status = mutableListOf()
        order.status shouldBe emptyList()
        order.toSource() shouldContainExactly mapOf("status" to emptyList<Nothing>())

        order.status = mutableListOf(1, 2)
        order.status shouldBe listOf(1, 2)
        order.toSource() shouldContainExactly mapOf("status" to listOf(1, 2))

        order.status.shouldNotBeNull().remove(2)
        order.status shouldBe listOf(1)
        order.toSource() shouldContainExactly mapOf("status" to listOf(1))

        shouldThrow<IllegalArgumentException> {
            order.fromSource(mapOf("status" to listOf(null)))
        }
        order.status shouldBe null
        order.toSource() shouldContainExactly emptyMap()
    }

    @Test
    fun requiredListOfOptionalValues() {
        class OrderDocSource : DocSource() {
            var status by OrderDoc.status.list().required()
        }

        val order = OrderDocSource()
        shouldThrow<IllegalStateException> {
            order.toSource()
        }

        shouldThrow<IllegalStateException> {
            order.status
        }

        shouldThrow<IllegalArgumentException> {
            order.fromSource(mapOf("status" to null))
        }
        shouldThrow<IllegalStateException> {
            order.toSource()
        }

        order.status = mutableListOf()
        order.status shouldBe emptyList()
        order.toSource() shouldBe mapOf("status" to emptyList<Nothing>())

        order.status = mutableListOf(1, 2, null)
        order.status shouldBe listOf(1, 2, null)
        order.toSource() shouldBe mapOf("status" to listOf(1, 2, null))

        order.status.removeAll { it == null}
        order.status shouldBe listOf(1, 2)
        order.toSource() shouldBe mapOf("status" to listOf(1, 2))

        order.fromSource(mapOf("status" to listOf(null)))
        order.status shouldBe listOf(null)
        order.toSource() shouldBe mapOf("status" to listOf(null))
    }

    @Test
    fun requiredListOfRequiredValues() {
        class OrderDocSource : DocSource() {
            var status by OrderDoc.status.required().list().required()
        }

        val order = OrderDocSource()
        shouldThrow<IllegalStateException> {
            order.toSource()
        }

        shouldThrow<IllegalStateException> {
            order.status
        }

        shouldThrow<IllegalArgumentException> {
            order.fromSource(mapOf("status" to null))
        }
        shouldThrow<IllegalStateException> {
            order.toSource()
        }

        order.status = mutableListOf()
        order.status shouldBe emptyList()
        order.toSource() shouldBe mapOf("status" to emptyList<Nothing>())

        order.status = mutableListOf(1, 2)
        order.status shouldBe listOf(1, 2)
        order.toSource() shouldBe mapOf("status" to listOf(1, 2))

        order.status.addAll(listOf(1, 2))
        order.status shouldBe listOf(1, 2, 1, 2)
        order.toSource() shouldBe mapOf("status" to listOf(1, 2, 1, 2))

        shouldThrow<IllegalArgumentException> {
            order.fromSource(mapOf("status" to listOf(null)))
        }
        shouldThrow<IllegalStateException> {
            order.toSource()
        }

        order.fromSource(mapOf("status" to listOf(2, 1)))
        order.status shouldBe listOf(2, 1)
        order.toSource() shouldBe mapOf("status" to listOf(2, 1))
    }

    @Test
    fun optionalSource() {
        class UserDocSource : DocSource() {
            var id by OrderDoc.user.id
        }

        class OrderDocSource : DocSource() {
            var user by OrderDoc.user.source(::UserDocSource)
        }

        val order = OrderDocSource()
        order.user.shouldBeNull()
        order.toSource() shouldBe emptyMap()

        order.fromSource(mapOf("user" to null))
        order.user.shouldBeNull()
        order.toSource() shouldBe mapOf("user" to null)

        order.fromSource(mapOf("user" to emptyMap<Nothing, Nothing>()))
        order.user.shouldNotBeNull().let { user ->
            user.id.shouldBeNull()
        }
        order.toSource() shouldBe mapOf("user" to emptyMap<Nothing, Nothing>())

        order.fromSource(mapOf("user" to mapOf("id" to 1)))
        order.user.shouldNotBeNull().let { user ->
            user.id shouldBe 1
        }
        order.toSource() shouldBe mapOf("user" to mapOf("id" to 1))

        order.user = null
        order.user.shouldBeNull()
        order.toSource() shouldBe mapOf("user" to null)

        order.user = UserDocSource().apply {
            id = 19
        }
        order.user?.id shouldBe 19
        order.toSource() shouldBe mapOf("user" to mapOf("id" to 19))
    }

    @Test
    fun requiredSource() {
        class UserDocSource : DocSource() {
            var id by OrderDoc.user.id
        }

        class OrderDocSource : DocSource() {
            var user by OrderDoc.user.source(::UserDocSource).required()
        }

        val order = OrderDocSource()
        shouldThrow<IllegalStateException> {
            order.user
        }
        shouldThrow<IllegalStateException> {
            order.toSource()
        }

        shouldThrow<IllegalArgumentException> {
            order.fromSource(mapOf("user" to null))
        }

        order.fromSource(mapOf("user" to emptyMap<Nothing, Nothing>()))
        order.user.shouldNotBeNull().let { user ->
            user.id.shouldBeNull()
        }
        order.toSource() shouldBe mapOf("user" to emptyMap<Nothing, Nothing>())

        order.fromSource(mapOf("user" to mapOf("id" to 1)))
        order.user.shouldNotBeNull().let { user ->
            user.id shouldBe 1
        }
        order.toSource() shouldContainExactly mapOf("user" to mapOf("id" to 1))

        order.user = UserDocSource().apply {
            id = 19
        }
        order.user.id shouldBe 19
        order.toSource() shouldContainExactly mapOf("user" to mapOf("id" to 19))
    }

    @Test
    fun optionalListOfOptionalSources() {
        class UserDocSource() : DocSource() {
            var id by OrderDoc.user.id

            constructor(id: Int?) : this() {
                this.id = id
            }
        }

        class OrderDocSource : DocSource() {
            var users by OrderDoc.user.source(::UserDocSource).list()
        }

        val order = OrderDocSource()
        order.users.shouldBeNull()
        order.toSource() shouldContainExactly emptyMap()

        order.fromSource(mapOf("user" to null))
        order.users.shouldBeNull()
        order.toSource() shouldContainExactly mapOf("user" to null)

        order.fromSource(mapOf("user" to emptyList<Nothing>()))
        order.users shouldBe emptyList()
        order.toSource() shouldContainExactly mapOf("user" to emptyList<Nothing>())

        order.fromSource(mapOf("user" to listOf(null)))
        order.users shouldBe listOf(null)
        order.toSource() shouldContainExactly mapOf("user" to listOf(null))

        order.fromSource(mapOf("user" to listOf(mapOf("id" to null))))
        order.users shouldBe listOf(UserDocSource(null))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to null)))

        order.fromSource(mapOf("user" to listOf(mapOf("id" to 1))))
        order.users shouldBe listOf(UserDocSource(1))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to 1)))

        order.fromSource(mapOf("user" to mapOf("id" to 2)))
        order.users shouldBe listOf(UserDocSource(2))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to 2)))

        order.users = mutableListOf(UserDocSource(id = 19))
        order.users.let { users ->
            users?.get(0)?.id shouldBe 19
        }
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to 19)))
    }

    @Test
    fun optionalListOfRequiredSources() {
        class UserDocSource() : DocSource() {
            var id by OrderDoc.user.id

            constructor(id: Int?) : this() {
                this.id = id
            }
        }

        class OrderDocSource : DocSource() {
            var users by OrderDoc.user.source(::UserDocSource).required().list()
        }

        val order = OrderDocSource()
        order.users.shouldBeNull()
        order.toSource() shouldContainExactly emptyMap()

        order.fromSource(mapOf("user" to null))
        order.users.shouldBeNull()
        order.toSource() shouldContainExactly mapOf("user" to null)

        order.fromSource(mapOf("user" to emptyList<Nothing>()))
        order.users shouldBe emptyList()
        order.toSource() shouldContainExactly mapOf("user" to emptyList<Nothing>())

        shouldThrow<IllegalArgumentException> {
            order.fromSource(mapOf("user" to listOf(null)))
        }
        order.toSource() shouldContainExactly emptyMap()

        order.fromSource(mapOf("user" to listOf(mapOf("id" to null))))
        order.users shouldBe listOf(UserDocSource(null))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to null)))

        order.fromSource(mapOf("user" to listOf(mapOf("id" to 1))))
        order.users shouldBe listOf(UserDocSource(1))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to 1)))

        order.fromSource(mapOf("user" to mapOf("id" to 2)))
        order.users shouldBe listOf(UserDocSource(2))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to 2)))

        order.users = mutableListOf(UserDocSource(id = 19))
        order.users.let { users ->
            users?.get(0)?.id shouldBe 19
        }
        order.toSource() shouldBe mapOf("user" to listOf(mapOf("id" to 19)))
    }

    @Test
    fun requiredListOfOptionalSources() {
        class UserDocSource() : DocSource() {
            var id by OrderDoc.user.id

            constructor(id: Int?) : this() {
                this.id = id
            }
        }

        class OrderDocSource : DocSource() {
            var users by OrderDoc.user.source(::UserDocSource).list().required()
        }

        val order = OrderDocSource()
        shouldThrow<IllegalStateException> {
            order.users
        }
        shouldThrow<IllegalStateException> {
            order.toSource()
        }

        shouldThrow<IllegalArgumentException> {
            order.fromSource(mapOf("user" to null))
        }

        order.fromSource(mapOf("user" to emptyList<Nothing>()))
        order.users shouldBe emptyList()
        order.toSource() shouldContainExactly mapOf("user" to emptyList<Nothing>())

        order.fromSource(mapOf("user" to listOf(null)))
        order.users shouldBe listOf(null)
        order.toSource() shouldContainExactly mapOf("user" to listOf(null))

        order.fromSource(mapOf("user" to listOf(mapOf("id" to null))))
        order.users shouldBe listOf(UserDocSource(null))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to null)))

        order.fromSource(mapOf("user" to listOf(mapOf("id" to 1))))
        order.users shouldBe listOf(UserDocSource(1))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to 1)))

        order.fromSource(mapOf("user" to mapOf("id" to 2)))
        order.users shouldBe listOf(UserDocSource(2))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to 2)))

        order.users = mutableListOf(UserDocSource(id = 19))
        order.users.let { users ->
            users[0]?.id shouldBe 19
        }
        order.toSource() shouldContainExactly  mapOf("user" to listOf(mapOf("id" to 19)))
    }

    @Test
    fun requiredListOfRequiredSources() {
        class UserDocSource() : DocSource() {
            var id by OrderDoc.user.id

            constructor(id: Int?) : this() {
                this.id = id
            }
        }

        class OrderDocSource : DocSource() {
            var users by OrderDoc.user.source(::UserDocSource).required().list().required()
        }

        val order = OrderDocSource()
        shouldThrow<IllegalStateException> {
            order.users
        }
        shouldThrow<IllegalStateException> {
            order.toSource()
        }

        shouldThrow<IllegalArgumentException> {
            order.fromSource(mapOf("user" to null))
        }

        order.fromSource(mapOf("user" to emptyList<Nothing>()))
        order.users shouldBe emptyList()
        order.toSource() shouldContainExactly mapOf("user" to emptyList<Nothing>())

        shouldThrow<IllegalArgumentException> {
            order.fromSource(mapOf("user" to listOf(null)))
        }
        shouldThrow<IllegalStateException> {
            order.toSource()
        }

        order.fromSource(mapOf("user" to listOf(mapOf("id" to null))))
        order.users shouldBe listOf(UserDocSource(null))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to null)))

        order.fromSource(mapOf("user" to listOf(mapOf("id" to 1))))
        order.users shouldBe listOf(UserDocSource(1))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to 1)))

        order.fromSource(mapOf("user" to mapOf("id" to 2)))
        order.users shouldBe listOf(UserDocSource(2))
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to 2)))

        order.users = mutableListOf(UserDocSource(id = 19))
        order.users.let { users ->
            users[0].id shouldBe 19
        }
        order.toSource() shouldContainExactly mapOf("user" to listOf(mapOf("id" to 19)))
    }

    @Test
    fun defaultValue() {
        class UserDocSource : DocSource() {
            var id by OrderDoc.user.id
        }

        class OrderDocSource : DocSource() {
            var id by OrderDoc.id.required()
            var status by OrderDoc.status.required().list().default { mutableListOf(0, 3) }
            var total by OrderDoc.total.default { 666.66f }
            var user by OrderDoc.user.source(::UserDocSource)
                .default { UserDocSource().apply { id = 777 } }
        }

        val order = OrderDocSource()
        shouldThrow<IllegalStateException> {
            order.id
        }
        shouldThrow<IllegalStateException> {
            order.toSource()
        }

        order.id = 111L

        order.status shouldBe listOf(0, 3)
        order.total shouldBe 666.66f
        order.user shouldBe UserDocSource().apply { id = 777 }

        order.toSource() shouldContainExactly mapOf(
            "id" to 111L,
            "status" to listOf(0, 3),
            "total" to 666.66f,
            "user" to mapOf("id" to 777)
        )
    }

    @Test
    fun defaultValue_overridden() {
        class OrderDocSource : DocSource() {
            var total by OrderDoc.total.default { 1.5F }
        }

        val order = OrderDocSource()
        order.total = 2.5F
        order.total shouldBe 2.5F
        order.toSource() shouldContainExactly mapOf("total" to 2.5F)

        order.fromSource(mapOf("total" to 3.5F))
        order.total shouldBe 3.5F

        order.fromSource(mapOf("total" to null))
        order.total shouldBe 1.5F

        order.total = 2.5F
        order.fromSource(emptySource())
        order.total shouldBe 1.5F
    }

    @Test
    fun subFields() {
        class ProductDocSource : DocSource() {
            var name by ProductDoc.name
        }

        val product = ProductDocSource()
        product.name.shouldBeNull()
        product.name = "Lamp"
        product.toSource() shouldContainExactly mapOf("name" to "Lamp")
        product.fromSource(mapOf("name" to "Desk"))
        product.name shouldBe "Desk"
    }

    @Test
    fun duplicateField() {
        class OrderDocSource : DocSource() {
            var status by OrderDoc.status
            var sameStatus by OrderDoc.status.required()
        }

        shouldThrow<IllegalStateException> {
            OrderDocSource()
        }.message shouldBe "Field [status] has already been bound to this document source"
    }

    @Test
    fun duplicateJoinField() {
        class QuestionDocSource : DocSource() {
            var join by QuestionDoc.join
            var otherJoin by OtherQuestionDoc.otherJoin
        }

        shouldThrow<IllegalStateException> {
            QuestionDocSource()
        }.message shouldBe
                "Join field has already been bound to this document source as [join] field"
    }

    private class PairDocSource(id: Long? = null) : DocSource() {
        var id by OrderDoc.id.required()
        var status by OrderDoc.status

        init {
            if (id != null) {
                this.id = id
            }
        }
    }

    private class OtherPairDocSource : DocSource() {
        var id by OrderDoc.id.required()
        var status by OrderDoc.status
    }

    private fun checkEqual(source: BaseDocSource, other: BaseDocSource) {
        (source == other) shouldBe true
        (other == source) shouldBe true
        source.hashCode() shouldBe other.hashCode()
    }

    private fun checkNotEqual(source: BaseDocSource, other: Any?) {
        (source == other) shouldBe false
    }

    @Test
    fun docSource_equality() {
        checkEqual(PairDocSource(1), PairDocSource(1))
        checkEqual(
            PairDocSource(1).apply { status = 2 },
            PairDocSource(1).apply { status = 2 },
        )
        // Required field is missing
        checkEqual(PairDocSource(), PairDocSource())

        checkNotEqual(PairDocSource(1), PairDocSource(2))
        checkNotEqual(PairDocSource(1), PairDocSource())
        checkNotEqual(PairDocSource(), PairDocSource(1))
        // A null value differs from a missing one
        checkNotEqual(PairDocSource(1), PairDocSource(1).apply { status = null })
        checkNotEqual(PairDocSource(1), OtherPairDocSource().apply { id = 1 })
        checkNotEqual(PairDocSource(1), DynDocSource(mapOf("id" to 1L)))
        checkNotEqual(PairDocSource(1), null)
    }

    @Test
    fun docSource_toString() {
        PairDocSource().toString() shouldBe "PairDocSource()"
        PairDocSource(1).toString() shouldBe "PairDocSource(id=1)"
        PairDocSource(1).apply { status = null }.toString() shouldBe "PairDocSource(id=1, status=null)"
    }

    @Test
    fun dynDocSource_equality() {
        val source = mapOf("id" to 1L, "status" to null, "user" to mapOf("id" to 2))
        checkEqual(DynDocSource(), DynDocSource())
        checkEqual(DynDocSource(source), DynDocSource(source))

        // Order of the fields doesn't matter
        checkEqual(
            DynDocSource(mapOf("id" to 1L, "status" to 2)),
            DynDocSource(mapOf("status" to 2, "id" to 1L)),
        )

        checkNotEqual(DynDocSource(source), DynDocSource())
        checkNotEqual(DynDocSource(source), source)
        checkNotEqual(DynDocSource(source), null)

        // Sub document knows about its place inside a parent
        val user = DynDocSource(source)[OrderDoc.user].shouldNotBeNull()
        user shouldNotBe DynDocSource(mapOf("id" to 2))
    }

    @Test
    fun dynDocSource_toString() {
        val order = DynDocSource(mapOf("user" to mapOf("id" to 1)))
        order.toString() shouldBe "DynDocSource(prefix = [], " +
                "source = {user=DynDocSource(prefix = [user], source = {id=1})})"
    }

    @Test
    fun dynDocSource_missingAndNullValues() {
        val order = DynDocSource()
        order["id"].shouldBeNull()
        order["user.id"].shouldBeNull()
        order[OrderDoc.user].shouldBeNull()
        order[OrderDoc.user.id].shouldBeNull()

        order[OrderDoc.id] = null
        order["status"] = null
        order[OrderDoc.user] = null
        order[OrderDoc.id].shouldBeNull()
        order[OrderDoc.user].shouldBeNull()
        order.toSource() shouldContainExactly mapOf("id" to null, "status" to null, "user" to null)

        order.clearSource()
        order.toSource() shouldContainExactly emptyMap()
    }

    @Test
    fun dynDocSource_subFields() {
        val product = DynDocSource()
        product[ProductDoc.name].shouldBeNull()
        product[ProductDoc.name] = "Lamp"
        product[ProductDoc.name] shouldBe "Lamp"
        product.toSource() shouldContainExactly mapOf("name" to "Lamp")
    }

    @Test
    fun dynDocSource_traverseThroughNotSubDocument() {
        val listMessage = "Cannot traverse through a list value: user"
        val valueMessage = "Expected sub document for field: user"
        for ((user, message) in listOf(listOf(mapOf("id" to 1)) to listMessage, 1 to valueMessage)) {
            val order = DynDocSource(mapOf("user" to user))
            shouldThrow<IllegalArgumentException> {
                order[OrderDoc.user.id]
            }.message shouldBe message
            shouldThrow<IllegalArgumentException> {
                order[OrderDoc.user.id] = 2
            }.message shouldBe message
            order.toSource() shouldContainExactly mapOf("user" to user)
        }
    }

    @Test
    fun dynDocSource_fieldOutsideOfSubDocument() {
        val order = DynDocSource(mapOf("user" to mapOf("opinion" to mapOf("rank" to 1))))

        val user = order[OrderDoc.user].shouldNotBeNull()
        shouldThrow<IllegalArgumentException> {
            user[OrderDoc.id]
        }.message shouldBe "Field name id does not start with sub document prefix: user"

        val opinion = order[OrderDoc.user.opinion].shouldNotBeNull()
        shouldThrow<IllegalArgumentException> {
            opinion[OrderDoc.id] = 1L
        }.message shouldBe "Field name id does not start with sub document prefix: user.opinion"
    }

    @Test
    fun dynDocSource_bindWrongSubDocument() {
        val order = DynDocSource()
        shouldThrow<IllegalArgumentException> {
            order[OrderDoc.user] = DynDocSource {
                it[OrderDoc.user.id] = 1
                it[OrderDoc.id] = 2L
            }
        }.message shouldBe "Cannot bind sub document to prefix user: another fields are present"
        shouldThrow<IllegalArgumentException> {
            order[OrderDoc.user] = DynDocSource(mapOf("id" to 1))
        }.message shouldBe "Cannot bind sub document to prefix user: another fields are present"
        shouldThrow<IllegalArgumentException> {
            order[OrderDoc.user] = DynDocSource(mapOf("user" to 1))
        }.message shouldBe "Expected sub document for field: user"
        order.toSource() shouldContainExactly emptyMap()
    }

    @Test
    fun dynDocSource_changeSubDocument() {
        val order = DynDocSource(mapOf("user" to mapOf("id" to 1)))
        val user = order[OrderDoc.user].shouldNotBeNull()

        user[OrderDoc.user.opinion.rating] = 5F
        user[OrderDoc.user.opinion].shouldNotBeNull()[OrderDoc.user.opinion.rating] shouldBe 5F
        order[OrderDoc.user.opinion].shouldNotBeNull()[OrderDoc.user.opinion.rating] shouldBe 5F

        user[OrderDoc.user.opinion] = DynDocSource {
            it[OrderDoc.user.opinion.rating] = 6F
        }
        order[OrderDoc.user.opinion].shouldNotBeNull()[OrderDoc.user.opinion.rating] shouldBe 6F
        order.toSource() shouldContainExactly mapOf(
            "user" to mapOf("id" to 1, "opinion" to mapOf("rank" to 6F))
        )
    }

    @Test
    fun dynDocSource_reuseSubDocument() {
        val order = DynDocSource(
            mapOf("user" to mapOf("id" to 1, "opinion" to mapOf("rank" to 5)))
        )

        val otherOrder = DynDocSource()
        otherOrder[OrderDoc.user] = order[OrderDoc.user]
        otherOrder[OrderDoc.user.opinion] = order[OrderDoc.user.opinion]
        otherOrder shouldBe order
        otherOrder.toSource() shouldBe order.toSource()

        shouldThrow<IllegalArgumentException> {
            otherOrder[OrderDoc.user] = order[OrderDoc.user.opinion]
        }
    }

    @Test
    fun dynDocSource_listOfSubDocuments() {
        val order = DynDocSource()
        val emptyUser = DynDocSource()
        order[OrderDoc.user.list()] = mutableListOf(
            DynDocSource {
                it[OrderDoc.user.id] = 1
                it[OrderDoc.user.opinion.rating] = 5F
            },
            null,
            emptyUser,
        )
        emptyUser[OrderDoc.user.id] = 2
        order.toSource() shouldContainExactly mapOf(
            "user" to listOf(
                mapOf("id" to 1, "opinion" to mapOf("rank" to 5F)),
                null,
                mapOf("id" to 2),
            )
        )
        order[OrderDoc.user.list()].shouldNotBeNull()[0].shouldNotBeNull().let { user ->
            user[OrderDoc.user.id] shouldBe 1
            user[OrderDoc.user.opinion.rating] shouldBe 5F
        }

        val otherOrder = DynDocSource()
        otherOrder[OrderDoc.user.list()] = order[OrderDoc.user.list()]
        otherOrder shouldBe order
    }

    @Test
    fun dynDocSource_listOfRelativeSubDocuments() {
        val rawUsers = listOf(
            mapOf("id" to 1, "opinion" to mapOf("rank" to 5)),
            mapOf("id" to 2, "opinion" to listOf(mapOf("rank" to 6), null)),
        )

        fun checkUsers(order: DynDocSource) {
            order.toSource() shouldContainExactly mapOf("user" to rawUsers)
            order shouldBe DynDocSource(mapOf("user" to rawUsers))

            val (user1, user2) = order[OrderDoc.user.list()].shouldNotBeNull()
            user1.shouldNotBeNull()[OrderDoc.user.id] shouldBe 1
            user1[OrderDoc.user.opinion.rating] shouldBe 5F
            user1[OrderDoc.user.opinion].shouldNotBeNull()[OrderDoc.user.opinion.rating] shouldBe 5F
            user2.shouldNotBeNull()[OrderDoc.user.id] shouldBe 2
            user2[OrderDoc.user.opinion.list()].shouldNotBeNull()[0]
                .shouldNotBeNull()[OrderDoc.user.opinion.rating] shouldBe 6F
        }

        val order = DynDocSource()
        order["user"] = rawUsers.map(::DynDocSource)
        checkUsers(order)

        order[OrderDoc.user.list()] = rawUsers.map(::DynDocSource).toMutableList()
        checkUsers(order)
    }

    object ProductDoc : Document() {
        class NameFields(field: BoundField<String, String>) : SubFields<String>(field) {
            val sort by keyword()
        }

        val name by text().subFields(::NameFields)
    }

    object QuestionDoc : Document() {
        val join by join(relations = mapOf("question" to listOf("answer")))
        val text by text()
    }

    object OtherQuestionDoc : Document() {
        val otherJoin by join("other_join", relations = mapOf("question" to listOf("answer")))
    }

    private class QuestionDocSource : DocSource() {
        var join by QuestionDoc.join
        var text by QuestionDoc.text
    }

    private class AnswerDocSource : DocSource() {
        var join by QuestionDoc.join.required()
        var text by QuestionDoc.text
    }

    private class OtherQuestionDocSource : DocSource() {
        var join by OtherQuestionDoc.otherJoin
    }

    private class WithoutJoinDocSource : DocSource() {
        var text by QuestionDoc.text
    }

    @Test
    fun docSourceFactory_byJoin() {
        val factory = DocSourceFactory.byJoin(
            "question" to ::QuestionDocSource,
            "answer" to ::AnswerDocSource,
        )
        fun createSource(join: Any): DocSource {
            val rawSource = mapOf("join" to join, "text" to "test")
            return factory(deserializer.wrapObj(mapOf("_source" to rawSource)))
                .apply { fromSource(rawSource) }
        }

        createSource("question")
            .shouldBeInstanceOf<QuestionDocSource>()
            .join shouldBe Join("question")
        createSource(mapOf("name" to "question"))
            .shouldBeInstanceOf<QuestionDocSource>()
            .join shouldBe Join("question")
        createSource(mapOf("name" to "answer", "parent" to "1"))
            .shouldBeInstanceOf<AnswerDocSource>()
            .join shouldBe Join("answer", "1")
        shouldThrow<IllegalStateException> {
            createSource("comment")
        }.message shouldBe "No source factory for 'comment' type"
    }

    @Test
    fun docSourceFactory_byJoin_wrongSources() {
        QuestionDocSource().getJoinFieldName() shouldBe "join"
        WithoutJoinDocSource().getJoinFieldName().shouldBeNull()

        shouldThrow<IllegalArgumentException> {
            DocSourceFactory.byJoin()
        }.message shouldBe "Missing join field"
        shouldThrow<IllegalArgumentException> {
            DocSourceFactory.byJoin("question" to ::WithoutJoinDocSource)
        }.message shouldBe "Missing join field"
        shouldThrow<IllegalArgumentException> {
            DocSourceFactory.byJoin(
                "question" to ::QuestionDocSource,
                "answer" to ::WithoutJoinDocSource,
            )
        }.message shouldBe "Missing join field"
        shouldThrow<IllegalArgumentException> {
            DocSourceFactory.byJoin(
                "question" to ::WithoutJoinDocSource,
                "answer" to ::AnswerDocSource,
            )
        }.message shouldBe "Missing join field"
        shouldThrow<IllegalArgumentException> {
            DocSourceFactory.byJoin(
                "question" to ::QuestionDocSource,
                "answer" to ::OtherQuestionDocSource,
            )
        }.message shouldBe "Document sources have different join fields: 'join' and 'other_join'"
    }
}
