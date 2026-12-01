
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



public interface CreatePrestamoMutation :
    com.google.firebase.dataconnect.generated.GeneratedMutation<
      PrestsvConnector,
      CreatePrestamoMutation.Data,
      CreatePrestamoMutation.Variables
    >
{
  
    @kotlinx.serialization.Serializable
  public data class Variables(
  
    val adminId: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
    val clienteId: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
    val montoPrestado: Double,
  
    val tasaInteres: Double,
  
    val montoTotal: Double,
  
    val saldoPendiente: Double,
  
    val plazoMeses: Int,
  
    val fechaInicio: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.TimestampSerializer::class) com.google.firebase.Timestamp,
  
    val diaPagoMensual: Int,
  
    val estado: String,
  
    val cuotasPagadas: com.google.firebase.dataconnect.OptionalVariable<Int?>,
  
    val cargoMoraFijo: com.google.firebase.dataconnect.OptionalVariable<Double?>,
  
  ) {
    
    
      
      @kotlin.DslMarker public annotation class BuilderDsl

      
      @BuilderDsl
      public interface Builder {
        public var adminId: java.util.UUID
        public var clienteId: java.util.UUID
        public var montoPrestado: Double
        public var tasaInteres: Double
        public var montoTotal: Double
        public var saldoPendiente: Double
        public var plazoMeses: Int
        public var fechaInicio: com.google.firebase.Timestamp
        public var diaPagoMensual: Int
        public var estado: String
        public var cuotasPagadas: Int?
        public var cargoMoraFijo: Double?
        
      }

      public companion object {
        
        @Suppress("NAME_SHADOWING")
        public fun build(
          adminId: java.util.UUID,clienteId: java.util.UUID,montoPrestado: Double,tasaInteres: Double,montoTotal: Double,saldoPendiente: Double,plazoMeses: Int,fechaInicio: com.google.firebase.Timestamp,diaPagoMensual: Int,estado: String,
          block_: Builder.() -> Unit
        ): Variables {
          var adminId= adminId
            var clienteId= clienteId
            var montoPrestado= montoPrestado
            var tasaInteres= tasaInteres
            var montoTotal= montoTotal
            var saldoPendiente= saldoPendiente
            var plazoMeses= plazoMeses
            var fechaInicio= fechaInicio
            var diaPagoMensual= diaPagoMensual
            var estado= estado
            var cuotasPagadas: com.google.firebase.dataconnect.OptionalVariable<Int?> =
                com.google.firebase.dataconnect.OptionalVariable.Undefined
            var cargoMoraFijo: com.google.firebase.dataconnect.OptionalVariable<Double?> =
                com.google.firebase.dataconnect.OptionalVariable.Undefined
            

          return object : Builder {
            override var adminId: java.util.UUID
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { adminId = value_ }
              
            override var clienteId: java.util.UUID
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { clienteId = value_ }
              
            override var montoPrestado: Double
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { montoPrestado = value_ }
              
            override var tasaInteres: Double
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { tasaInteres = value_ }
              
            override var montoTotal: Double
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { montoTotal = value_ }
              
            override var saldoPendiente: Double
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { saldoPendiente = value_ }
              
            override var plazoMeses: Int
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { plazoMeses = value_ }
              
            override var fechaInicio: com.google.firebase.Timestamp
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { fechaInicio = value_ }
              
            override var diaPagoMensual: Int
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { diaPagoMensual = value_ }
              
            override var estado: String
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { estado = value_ }
              
            override var cuotasPagadas: Int?
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { cuotasPagadas = com.google.firebase.dataconnect.OptionalVariable.Value(value_) }
              
            override var cargoMoraFijo: Double?
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { cargoMoraFijo = com.google.firebase.dataconnect.OptionalVariable.Value(value_) }
              
            
          }.apply(block_)
          .let {
            Variables(
              adminId=adminId,clienteId=clienteId,montoPrestado=montoPrestado,tasaInteres=tasaInteres,montoTotal=montoTotal,saldoPendiente=saldoPendiente,plazoMeses=plazoMeses,fechaInicio=fechaInicio,diaPagoMensual=diaPagoMensual,estado=estado,cuotasPagadas=cuotasPagadas,cargoMoraFijo=cargoMoraFijo,
            )
          }
        }
      }
    
  }
  

  
    @kotlinx.serialization.Serializable
  public data class Data(
  
    val prestamo_insert: PrestamoKey,
  
  ) {
    
    
  }
  

  public companion object {
    public val operationName: String = "CreatePrestamo"

    public val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data> =
      kotlinx.serialization.serializer()

    public val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables> =
      kotlinx.serialization.serializer()
  }
}

public fun CreatePrestamoMutation.ref(
  
    adminId: java.util.UUID,clienteId: java.util.UUID,montoPrestado: Double,tasaInteres: Double,montoTotal: Double,saldoPendiente: Double,plazoMeses: Int,fechaInicio: com.google.firebase.Timestamp,diaPagoMensual: Int,estado: String,

  
    block_: CreatePrestamoMutation.Variables.Builder.() -> Unit = {}
  
): com.google.firebase.dataconnect.MutationRef<
    CreatePrestamoMutation.Data,
    CreatePrestamoMutation.Variables
  > =
  ref(
    
      CreatePrestamoMutation.Variables.build(
        adminId=adminId,clienteId=clienteId,montoPrestado=montoPrestado,tasaInteres=tasaInteres,montoTotal=montoTotal,saldoPendiente=saldoPendiente,plazoMeses=plazoMeses,fechaInicio=fechaInicio,diaPagoMensual=diaPagoMensual,estado=estado,
  
    block_
      )
    
  )

public suspend fun CreatePrestamoMutation.execute(

  
    
      adminId: java.util.UUID,clienteId: java.util.UUID,montoPrestado: Double,tasaInteres: Double,montoTotal: Double,saldoPendiente: Double,plazoMeses: Int,fechaInicio: com.google.firebase.Timestamp,diaPagoMensual: Int,estado: String,

  
    block_: CreatePrestamoMutation.Variables.Builder.() -> Unit = {}

  ): com.google.firebase.dataconnect.MutationResult<
    CreatePrestamoMutation.Data,
    CreatePrestamoMutation.Variables
  > =
  ref(
    
      adminId=adminId,clienteId=clienteId,montoPrestado=montoPrestado,tasaInteres=tasaInteres,montoTotal=montoTotal,saldoPendiente=saldoPendiente,plazoMeses=plazoMeses,fechaInicio=fechaInicio,diaPagoMensual=diaPagoMensual,estado=estado,
  
    block_
    
  ).execute()


