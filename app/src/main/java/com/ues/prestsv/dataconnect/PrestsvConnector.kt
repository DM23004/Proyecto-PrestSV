
@file:Suppress(
  "KotlinRedundantDiagnosticSuppress",
  "PropertyName",
  "MayBeConstant",
  "RedundantVisibilityModifier",
  "RedundantCompanionReference",
  "RemoveEmptyClassBody",
  "SpellCheckingInspection",
  "unused",
)

package com.ues.prestsv.dataconnect

import com.google.firebase.dataconnect.getInstance as _fdcGetInstance
import kotlin.time.Duration.Companion.milliseconds as _milliseconds

public interface PrestsvConnector : com.google.firebase.dataconnect.generated.GeneratedConnector<PrestsvConnector> {
  override val dataConnect: com.google.firebase.dataconnect.FirebaseDataConnect


  public val actualizarSaldoPrestamo: ActualizarSaldoPrestamoMutation

  public val createCliente: CreateClienteMutation

  public val createPrestamo: CreatePrestamoMutation

  public val createUser: CreateUserMutation

  public val getClienteById: GetClienteByIdQuery

  public val getClientesByAdmin: GetClientesByAdminQuery

  public val getHistorialPagos: GetHistorialPagosQuery

  public val getPrestamosByCliente: GetPrestamosByClienteQuery

  public val getPrestamosDashboard: GetPrestamosDashboardQuery

  public val getUserByUid: GetUserByUidQuery

  public val registrarPago: RegistrarPagoMutation

  public val updateCliente: UpdateClienteMutation

  public val updateMiNombre: UpdateMiNombreMutation


  public companion object {
    @Suppress("MemberVisibilityCanBePrivate")
    public val config: com.google.firebase.dataconnect.ConnectorConfig = com.google.firebase.dataconnect.ConnectorConfig(
      connector = "prestsv",
      location = "us-east4",
      serviceId = "prestsv-service",
    )

    public fun getInstance(
      dataConnect: com.google.firebase.dataconnect.FirebaseDataConnect
    ):PrestsvConnector = synchronized(instances) {
      instances.getOrPut(dataConnect) {
        PrestsvConnectorImpl(dataConnect)
      }
    }

    private val instances = java.util.WeakHashMap<com.google.firebase.dataconnect.FirebaseDataConnect, PrestsvConnectorImpl>()


  }
}

public val PrestsvConnector.Companion.instance:PrestsvConnector
  get() = getInstance(com.google.firebase.dataconnect.FirebaseDataConnect._fdcGetInstance(
    config
  ))

public fun PrestsvConnector.Companion.getInstance(
  settings: com.google.firebase.dataconnect.DataConnectSettings = com.google.firebase.dataconnect.DataConnectSettings()
):PrestsvConnector =
  getInstance(com.google.firebase.dataconnect.FirebaseDataConnect._fdcGetInstance(config, settings))

public fun PrestsvConnector.Companion.getInstance(
  app: com.google.firebase.FirebaseApp,
  settings: com.google.firebase.dataconnect.DataConnectSettings = com.google.firebase.dataconnect.DataConnectSettings()
):PrestsvConnector =
  getInstance(com.google.firebase.dataconnect.FirebaseDataConnect._fdcGetInstance(app, config, settings))

private class PrestsvConnectorImpl(
  override val dataConnect: com.google.firebase.dataconnect.FirebaseDataConnect
) : PrestsvConnector {

  override val actualizarSaldoPrestamo by lazy(LazyThreadSafetyMode.PUBLICATION) {
    ActualizarSaldoPrestamoMutationImpl(this)
  }

  override val createCliente by lazy(LazyThreadSafetyMode.PUBLICATION) {
    CreateClienteMutationImpl(this)
  }

  override val createPrestamo by lazy(LazyThreadSafetyMode.PUBLICATION) {
    CreatePrestamoMutationImpl(this)
  }

  override val createUser by lazy(LazyThreadSafetyMode.PUBLICATION) {
    CreateUserMutationImpl(this)
  }

  override val getClienteById by lazy(LazyThreadSafetyMode.PUBLICATION) {
    GetClienteByIdQueryImpl(this)
  }

  override val getClientesByAdmin by lazy(LazyThreadSafetyMode.PUBLICATION) {
    GetClientesByAdminQueryImpl(this)
  }

  override val getHistorialPagos by lazy(LazyThreadSafetyMode.PUBLICATION) {
    GetHistorialPagosQueryImpl(this)
  }

  override val getPrestamosByCliente by lazy(LazyThreadSafetyMode.PUBLICATION) {
    GetPrestamosByClienteQueryImpl(this)
  }

  override val getPrestamosDashboard by lazy(LazyThreadSafetyMode.PUBLICATION) {
    GetPrestamosDashboardQueryImpl(this)
  }

  override val getUserByUid by lazy(LazyThreadSafetyMode.PUBLICATION) {
    GetUserByUidQueryImpl(this)
  }

  override val registrarPago by lazy(LazyThreadSafetyMode.PUBLICATION) {
    RegistrarPagoMutationImpl(this)
  }

  override val updateCliente by lazy(LazyThreadSafetyMode.PUBLICATION) {
    UpdateClienteMutationImpl(this)
  }

  override val updateMiNombre by lazy(LazyThreadSafetyMode.PUBLICATION) {
    UpdateMiNombreMutationImpl(this)
  }


  @com.google.firebase.dataconnect.ExperimentalFirebaseDataConnect
  override fun operations(): List<com.google.firebase.dataconnect.generated.GeneratedOperation<PrestsvConnector, *, *>> =
    queries() + mutations()

  @com.google.firebase.dataconnect.ExperimentalFirebaseDataConnect
  override fun mutations(): List<com.google.firebase.dataconnect.generated.GeneratedMutation<PrestsvConnector, *, *>> =
    listOf(
      actualizarSaldoPrestamo,
      createCliente,
      createPrestamo,
      createUser,
      registrarPago,
      updateCliente,
      updateMiNombre,

      )

  @com.google.firebase.dataconnect.ExperimentalFirebaseDataConnect
  override fun queries(): List<com.google.firebase.dataconnect.generated.GeneratedQuery<PrestsvConnector, *, *>> =
    listOf(
      getClienteById,
      getClientesByAdmin,
      getHistorialPagos,
      getPrestamosByCliente,
      getPrestamosDashboard,
      getUserByUid,

      )

  @com.google.firebase.dataconnect.ExperimentalFirebaseDataConnect
  override fun copy(dataConnect: com.google.firebase.dataconnect.FirebaseDataConnect) =
    PrestsvConnectorImpl(dataConnect)

  override fun equals(other: Any?): Boolean =
    other is PrestsvConnectorImpl &&
            other.dataConnect == dataConnect

  override fun hashCode(): Int =
    java.util.Objects.hash(
      "PrestsvConnectorImpl",
      dataConnect,
    )

  override fun toString(): String =
    "PrestsvConnectorImpl(dataConnect=$dataConnect)"
}



private open class PrestsvConnectorGeneratedQueryImpl<Data, Variables>(
  override val connector: PrestsvConnector,
  override val operationName: String,
  override val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data>,
  override val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables>,
) : com.google.firebase.dataconnect.generated.GeneratedQuery<PrestsvConnector, Data, Variables> {

  @com.google.firebase.dataconnect.ExperimentalFirebaseDataConnect
  override fun copy(
    connector: PrestsvConnector,
    operationName: String,
    dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data>,
    variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables>,
  ) =
    PrestsvConnectorGeneratedQueryImpl(
      connector, operationName, dataDeserializer, variablesSerializer
    )

  @com.google.firebase.dataconnect.ExperimentalFirebaseDataConnect
  override fun <NewVariables> withVariablesSerializer(
    variablesSerializer: kotlinx.serialization.SerializationStrategy<NewVariables>
  ) =
    PrestsvConnectorGeneratedQueryImpl(
      connector, operationName, dataDeserializer, variablesSerializer
    )

  @com.google.firebase.dataconnect.ExperimentalFirebaseDataConnect
  override fun <NewData> withDataDeserializer(
    dataDeserializer: kotlinx.serialization.DeserializationStrategy<NewData>
  ) =
    PrestsvConnectorGeneratedQueryImpl(
      connector, operationName, dataDeserializer, variablesSerializer
    )

  override fun equals(other: Any?): Boolean =
    other is PrestsvConnectorGeneratedQueryImpl<*,*> &&
            other.connector == connector &&
            other.operationName == operationName &&
            other.dataDeserializer == dataDeserializer &&
            other.variablesSerializer == variablesSerializer

  override fun hashCode(): Int =
    java.util.Objects.hash(
      "PrestsvConnectorGeneratedQueryImpl",
      connector, operationName, dataDeserializer, variablesSerializer
    )

  override fun toString(): String =
    "PrestsvConnectorGeneratedQueryImpl(" +
            "operationName=$operationName, " +
            "dataDeserializer=$dataDeserializer, " +
            "variablesSerializer=$variablesSerializer, " +
            "connector=$connector)"
}

private open class PrestsvConnectorGeneratedMutationImpl<Data, Variables>(
  override val connector: PrestsvConnector,
  override val operationName: String,
  override val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data>,
  override val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables>,
) : com.google.firebase.dataconnect.generated.GeneratedMutation<PrestsvConnector, Data, Variables> {

  @com.google.firebase.dataconnect.ExperimentalFirebaseDataConnect
  override fun copy(
    connector: PrestsvConnector,
    operationName: String,
    dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data>,
    variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables>,
  ) =
    PrestsvConnectorGeneratedMutationImpl(
      connector, operationName, dataDeserializer, variablesSerializer
    )

  @com.google.firebase.dataconnect.ExperimentalFirebaseDataConnect
  override fun <NewVariables> withVariablesSerializer(
    variablesSerializer: kotlinx.serialization.SerializationStrategy<NewVariables>
  ) =
    PrestsvConnectorGeneratedMutationImpl(
      connector, operationName, dataDeserializer, variablesSerializer
    )

  @com.google.firebase.dataconnect.ExperimentalFirebaseDataConnect
  override fun <NewData> withDataDeserializer(
    dataDeserializer: kotlinx.serialization.DeserializationStrategy<NewData>
  ) =
    PrestsvConnectorGeneratedMutationImpl(
      connector, operationName, dataDeserializer, variablesSerializer
    )

  override fun equals(other: Any?): Boolean =
    other is PrestsvConnectorGeneratedMutationImpl<*,*> &&
            other.connector == connector &&
            other.operationName == operationName &&
            other.dataDeserializer == dataDeserializer &&
            other.variablesSerializer == variablesSerializer

  override fun hashCode(): Int =
    java.util.Objects.hash(
      "PrestsvConnectorGeneratedMutationImpl",
      connector, operationName, dataDeserializer, variablesSerializer
    )

  override fun toString(): String =
    "PrestsvConnectorGeneratedMutationImpl(" +
            "operationName=$operationName, " +
            "dataDeserializer=$dataDeserializer, " +
            "variablesSerializer=$variablesSerializer, " +
            "connector=$connector)"
}



private class ActualizarSaldoPrestamoMutationImpl(
  connector: PrestsvConnector
):
  ActualizarSaldoPrestamoMutation,
  PrestsvConnectorGeneratedMutationImpl<
          ActualizarSaldoPrestamoMutation.Data,
          ActualizarSaldoPrestamoMutation.Variables
          >(
    connector,
    ActualizarSaldoPrestamoMutation.Companion.operationName,
    ActualizarSaldoPrestamoMutation.Companion.dataDeserializer,
    ActualizarSaldoPrestamoMutation.Companion.variablesSerializer,
  )


private class CreateClienteMutationImpl(
  connector: PrestsvConnector
):
  CreateClienteMutation,
  PrestsvConnectorGeneratedMutationImpl<
          CreateClienteMutation.Data,
          CreateClienteMutation.Variables
          >(
    connector,
    CreateClienteMutation.Companion.operationName,
    CreateClienteMutation.Companion.dataDeserializer,
    CreateClienteMutation.Companion.variablesSerializer,
  )


private class CreatePrestamoMutationImpl(
  connector: PrestsvConnector
):
  CreatePrestamoMutation,
  PrestsvConnectorGeneratedMutationImpl<
          CreatePrestamoMutation.Data,
          CreatePrestamoMutation.Variables
          >(
    connector,
    CreatePrestamoMutation.Companion.operationName,
    CreatePrestamoMutation.Companion.dataDeserializer,
    CreatePrestamoMutation.Companion.variablesSerializer,
  )


private class CreateUserMutationImpl(
  connector: PrestsvConnector
):
  CreateUserMutation,
  PrestsvConnectorGeneratedMutationImpl<
          CreateUserMutation.Data,
          CreateUserMutation.Variables
          >(
    connector,
    CreateUserMutation.Companion.operationName,
    CreateUserMutation.Companion.dataDeserializer,
    CreateUserMutation.Companion.variablesSerializer,
  )


private class GetClienteByIdQueryImpl(
  connector: PrestsvConnector
):
  GetClienteByIdQuery,
  PrestsvConnectorGeneratedQueryImpl<
          GetClienteByIdQuery.Data,
          GetClienteByIdQuery.Variables
          >(
    connector,
    GetClienteByIdQuery.Companion.operationName,
    GetClienteByIdQuery.Companion.dataDeserializer,
    GetClienteByIdQuery.Companion.variablesSerializer,
  )


private class GetClientesByAdminQueryImpl(
  connector: PrestsvConnector
):
  GetClientesByAdminQuery,
  PrestsvConnectorGeneratedQueryImpl<
          GetClientesByAdminQuery.Data,
          GetClientesByAdminQuery.Variables
          >(
    connector,
    GetClientesByAdminQuery.Companion.operationName,
    GetClientesByAdminQuery.Companion.dataDeserializer,
    GetClientesByAdminQuery.Companion.variablesSerializer,
  )


private class GetHistorialPagosQueryImpl(
  connector: PrestsvConnector
):
  GetHistorialPagosQuery,
  PrestsvConnectorGeneratedQueryImpl<
          GetHistorialPagosQuery.Data,
          GetHistorialPagosQuery.Variables
          >(
    connector,
    GetHistorialPagosQuery.Companion.operationName,
    GetHistorialPagosQuery.Companion.dataDeserializer,
    GetHistorialPagosQuery.Companion.variablesSerializer,
  )


private class GetPrestamosByClienteQueryImpl(
  connector: PrestsvConnector
):
  GetPrestamosByClienteQuery,
  PrestsvConnectorGeneratedQueryImpl<
          GetPrestamosByClienteQuery.Data,
          GetPrestamosByClienteQuery.Variables
          >(
    connector,
    GetPrestamosByClienteQuery.Companion.operationName,
    GetPrestamosByClienteQuery.Companion.dataDeserializer,
    GetPrestamosByClienteQuery.Companion.variablesSerializer,
  )


private class GetPrestamosDashboardQueryImpl(
  connector: PrestsvConnector
):
  GetPrestamosDashboardQuery,
  PrestsvConnectorGeneratedQueryImpl<
          GetPrestamosDashboardQuery.Data,
          GetPrestamosDashboardQuery.Variables
          >(
    connector,
    GetPrestamosDashboardQuery.Companion.operationName,
    GetPrestamosDashboardQuery.Companion.dataDeserializer,
    GetPrestamosDashboardQuery.Companion.variablesSerializer,
  )


private class GetUserByUidQueryImpl(
  connector: PrestsvConnector
):
  GetUserByUidQuery,
  PrestsvConnectorGeneratedQueryImpl<
          GetUserByUidQuery.Data,
          GetUserByUidQuery.Variables
          >(
    connector,
    GetUserByUidQuery.Companion.operationName,
    GetUserByUidQuery.Companion.dataDeserializer,
    GetUserByUidQuery.Companion.variablesSerializer,
  )


private class RegistrarPagoMutationImpl(
  connector: PrestsvConnector
):
  RegistrarPagoMutation,
  PrestsvConnectorGeneratedMutationImpl<
          RegistrarPagoMutation.Data,
          RegistrarPagoMutation.Variables
          >(
    connector,
    RegistrarPagoMutation.Companion.operationName,
    RegistrarPagoMutation.Companion.dataDeserializer,
    RegistrarPagoMutation.Companion.variablesSerializer,
  )


private class UpdateClienteMutationImpl(
  connector: PrestsvConnector
):
  UpdateClienteMutation,
  PrestsvConnectorGeneratedMutationImpl<
          UpdateClienteMutation.Data,
          UpdateClienteMutation.Variables
          >(
    connector,
    UpdateClienteMutation.Companion.operationName,
    UpdateClienteMutation.Companion.dataDeserializer,
    UpdateClienteMutation.Companion.variablesSerializer,
  )


private class UpdateMiNombreMutationImpl(
  connector: PrestsvConnector
):
  UpdateMiNombreMutation,
  PrestsvConnectorGeneratedMutationImpl<
          UpdateMiNombreMutation.Data,
          UpdateMiNombreMutation.Variables
          >(
    connector,
    UpdateMiNombreMutation.Companion.operationName,
    UpdateMiNombreMutation.Companion.dataDeserializer,
    UpdateMiNombreMutation.Companion.variablesSerializer,
  )
