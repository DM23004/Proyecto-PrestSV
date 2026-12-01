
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



public interface RegistrarPagoMutation :
    com.google.firebase.dataconnect.generated.GeneratedMutation<
      PrestsvConnector,
      RegistrarPagoMutation.Data,
      RegistrarPagoMutation.Variables
    >
{
  
    @kotlinx.serialization.Serializable
  public data class Variables(
  
    val adminId: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
    val prestamoId: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
    val clienteId: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.UUIDSerializer::class) java.util.UUID,
  
    val montoPagado: Double,
  
    val cargoMoraPagado: com.google.firebase.dataconnect.OptionalVariable<Double?>,
  
    val tipoPago: String,
  
    val fechaPago: @kotlinx.serialization.Serializable(with = com.google.firebase.dataconnect.serializers.TimestampSerializer::class) com.google.firebase.Timestamp,
  
  ) {
    
    
      
      @kotlin.DslMarker public annotation class BuilderDsl

      
      @BuilderDsl
      public interface Builder {
        public var adminId: java.util.UUID
        public var prestamoId: java.util.UUID
        public var clienteId: java.util.UUID
        public var montoPagado: Double
        public var cargoMoraPagado: Double?
        public var tipoPago: String
        public var fechaPago: com.google.firebase.Timestamp
        
      }

      public companion object {
        
        @Suppress("NAME_SHADOWING")
        public fun build(
          adminId: java.util.UUID,prestamoId: java.util.UUID,clienteId: java.util.UUID,montoPagado: Double,tipoPago: String,fechaPago: com.google.firebase.Timestamp,
          block_: Builder.() -> Unit
        ): Variables {
          var adminId= adminId
            var prestamoId= prestamoId
            var clienteId= clienteId
            var montoPagado= montoPagado
            var cargoMoraPagado: com.google.firebase.dataconnect.OptionalVariable<Double?> =
                com.google.firebase.dataconnect.OptionalVariable.Undefined
            var tipoPago= tipoPago
            var fechaPago= fechaPago
            

          return object : Builder {
            override var adminId: java.util.UUID
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { adminId = value_ }
              
            override var prestamoId: java.util.UUID
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { prestamoId = value_ }
              
            override var clienteId: java.util.UUID
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { clienteId = value_ }
              
            override var montoPagado: Double
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { montoPagado = value_ }
              
            override var cargoMoraPagado: Double?
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { cargoMoraPagado = com.google.firebase.dataconnect.OptionalVariable.Value(value_) }
              
            override var tipoPago: String
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { tipoPago = value_ }
              
            override var fechaPago: com.google.firebase.Timestamp
              get() = throw UnsupportedOperationException("getting builder values is not supported")
              set(value_) { fechaPago = value_ }
              
            
          }.apply(block_)
          .let {
            Variables(
              adminId=adminId,prestamoId=prestamoId,clienteId=clienteId,montoPagado=montoPagado,cargoMoraPagado=cargoMoraPagado,tipoPago=tipoPago,fechaPago=fechaPago,
            )
          }
        }
      }
    
  }
  

  
    @kotlinx.serialization.Serializable
  public data class Data(
  
    val pago_insert: PagoKey,
  
  ) {
    
    
  }
  

  public companion object {
    public val operationName: String = "RegistrarPago"

    public val dataDeserializer: kotlinx.serialization.DeserializationStrategy<Data> =
      kotlinx.serialization.serializer()

    public val variablesSerializer: kotlinx.serialization.SerializationStrategy<Variables> =
      kotlinx.serialization.serializer()
  }
}

public fun RegistrarPagoMutation.ref(
  
    adminId: java.util.UUID,prestamoId: java.util.UUID,clienteId: java.util.UUID,montoPagado: Double,tipoPago: String,fechaPago: com.google.firebase.Timestamp,

  
    block_: RegistrarPagoMutation.Variables.Builder.() -> Unit = {}
  
): com.google.firebase.dataconnect.MutationRef<
    RegistrarPagoMutation.Data,
    RegistrarPagoMutation.Variables
  > =
  ref(
    
      RegistrarPagoMutation.Variables.build(
        adminId=adminId,prestamoId=prestamoId,clienteId=clienteId,montoPagado=montoPagado,tipoPago=tipoPago,fechaPago=fechaPago,
  
    block_
      )
    
  )

public suspend fun RegistrarPagoMutation.execute(

  
    
      adminId: java.util.UUID,prestamoId: java.util.UUID,clienteId: java.util.UUID,montoPagado: Double,tipoPago: String,fechaPago: com.google.firebase.Timestamp,

  
    block_: RegistrarPagoMutation.Variables.Builder.() -> Unit = {}

  ): com.google.firebase.dataconnect.MutationResult<
    RegistrarPagoMutation.Data,
    RegistrarPagoMutation.Variables
  > =
  ref(
    
      adminId=adminId,prestamoId=prestamoId,clienteId=clienteId,montoPagado=montoPagado,tipoPago=tipoPago,fechaPago=fechaPago,
  
    block_
    
  ).execute()


