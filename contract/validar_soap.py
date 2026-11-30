#!/usr/bin/env python3
"""Pruebas de contrato del servicio SOAP de la obra social (legado simulado).

Valida contra docs/obrasocial.wsdl, el WSDL publicado en el repo:

  1. El WSDL que sirve la app (?wsdl) declara las mismas operaciones y los
     mismos elementos de esquema que docs/obrasocial.wsdl.
  2. Cada request que se envia es valido segun el esquema XSD del WSDL.
  3. Cada respuesta (de exito o SOAP Fault) es valida segun el mismo esquema:
     el elemento <operacion>Response, o el detalle PedidoInvalido del Fault.

Uso: validar_soap.py [URL_SOAP] [RUTA_WSDL]
Sale con codigo 1 si alguna validacion falla.
"""
import sys
import urllib.error
import urllib.request

from lxml import etree

URL = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080/mediconecta/legado/obrasocial"
WSDL = sys.argv[2] if len(sys.argv) > 2 else "docs/obrasocial.wsdl"

NS_WSDL = "http://schemas.xmlsoap.org/wsdl/"
NS_XSD = "http://www.w3.org/2001/XMLSchema"
NS_SOAP = "http://schemas.xmlsoap.org/soap/envelope/"
NS = "http://legado.obrasocial.example/"

fallos = []
pruebas = 0


def verificar(descripcion, ok, detalle=""):
    global pruebas
    pruebas += 1
    print(("  ok   " if ok else "  FALLA") + " " + descripcion + ("" if ok else "\n         " + str(detalle)))
    if not ok:
        fallos.append(descripcion)


def esquema_de(wsdl_xml):
    """Extrae el <xs:schema> embebido en el WSDL y lo compila."""
    schema = wsdl_xml.find(".//{%s}schema" % NS_XSD)
    return schema, etree.XMLSchema(schema)


def firma(wsdl_xml):
    """Operaciones del portType y elementos globales del esquema."""
    ops = {op.get("name") for op in wsdl_xml.iterfind(".//{%s}portType/{%s}operation" % (NS_WSDL, NS_WSDL))}
    elementos = {e.get("name") + ":" + e.get("type")
                 for e in wsdl_xml.iterfind(".//{%s}schema/{%s}element" % (NS_XSD, NS_XSD))}
    return ops, elementos


def llamar(cuerpo_xml):
    sobre = ('<soapenv:Envelope xmlns:soapenv="%s" xmlns:os="%s"><soapenv:Body>%s</soapenv:Body></soapenv:Envelope>'
             % (NS_SOAP, NS, cuerpo_xml))
    req = urllib.request.Request(URL, data=sobre.encode("utf-8"), method="POST",
                                 headers={"Content-Type": "text/xml; charset=utf-8", "SOAPAction": '""'})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.status, etree.fromstring(r.read())
    except urllib.error.HTTPError as e:
        return e.code, etree.fromstring(e.read())


def cuerpo(op, **campos):
    interior = "".join("<%s>%s</%s>" % (k, v, k) for k, v in campos.items())
    return "<os:%s>%s</os:%s>" % (op, interior, op)


def hijo_del_body(respuesta):
    body = respuesta.find("{%s}Body" % NS_SOAP)
    return body[0]


def sin_prefijos_de_ns(elemento):
    """Copia el elemento solo con su namespace propio, lista para validar."""
    return etree.fromstring(etree.tostring(elemento))


wsdl_doc = etree.parse(WSDL).getroot()
schema_doc, xsd = esquema_de(wsdl_doc)

print("== 1. El WSDL publicado coincide con el que sirve la app")
with urllib.request.urlopen(URL + "?wsdl", timeout=30) as r:
    wsdl_vivo = etree.fromstring(r.read())
ops_doc, el_doc = firma(wsdl_doc)
ops_vivo, el_vivo = firma(wsdl_vivo)
verificar("mismas operaciones %s" % sorted(ops_doc), ops_doc == ops_vivo,
          "docs: %s / app: %s" % (sorted(ops_doc), sorted(ops_vivo)))
verificar("mismos elementos del esquema (%d)" % len(el_doc), el_doc == el_vivo,
          "solo en docs: %s / solo en la app: %s" % (sorted(el_doc - el_vivo), sorted(el_vivo - el_doc)))

print("== 2. Requests y respuestas de exito validan contra el esquema")
casos_ok = [
    ("validarCobertura", dict(dni="30111222", numeroAfiliado="OS-1001", codigoPrestacion="CONSULTA")),
    ("validarCobertura", dict(dni="30333444", numeroAfiliado="OS-2002", codigoPrestacion="CONSULTA")),
    ("autorizarPrestacion", dict(dni="30111222", numeroAfiliado="OS-1001", codigoPrestacion="CONSULTA")),
    ("autorizarPrestacion", dict(dni="30333444", numeroAfiliado="OS-2002", codigoPrestacion="CONSULTA")),
]
autorizacion = None
for op, campos in casos_ok:
    pedido = cuerpo(op, **campos)
    req_el = etree.fromstring(pedido.replace("<os:%s>" % op, '<os:%s xmlns:os="%s">' % (op, NS), 1))
    # El request lleva elementos sin namespace (elementFormDefault=unqualified): el XSD lo exige asi.
    verificar("%s %s: request valido" % (op, campos["numeroAfiliado"]), xsd.validate(req_el), xsd.error_log)
    estado, resp = llamar(pedido)
    verificar("%s %s: HTTP 200" % (op, campos["numeroAfiliado"]), estado == 200, estado)
    nodo = hijo_del_body(resp)
    verificar("%s %s: devuelve %sResponse" % (op, campos["numeroAfiliado"], op),
              etree.QName(nodo).localname == op + "Response", etree.QName(nodo).localname)
    verificar("%s %s: respuesta valida contra el esquema" % (op, campos["numeroAfiliado"]),
              xsd.validate(sin_prefijos_de_ns(nodo)), xsd.error_log)
    if op == "autorizarPrestacion" and autorizacion is None:
        autorizacion = nodo.findtext(".//numeroAutorizacion")

print("== 3. presentarReclamo (exito) con la autorizacion obtenida")
verificar("hay un numeroAutorizacion para reclamar", bool(autorizacion), autorizacion)
pedido = cuerpo("presentarReclamo", dni="30111222", numeroAfiliado="OS-1001", numeroAutorizacion=autorizacion)
req_el = etree.fromstring(pedido.replace("<os:presentarReclamo>", '<os:presentarReclamo xmlns:os="%s">' % NS, 1))
verificar("presentarReclamo: request valido", xsd.validate(req_el), xsd.error_log)
estado, resp = llamar(pedido)
nodo = hijo_del_body(resp)
verificar("presentarReclamo: HTTP 200", estado == 200, estado)
verificar("presentarReclamo: respuesta valida contra el esquema", xsd.validate(sin_prefijos_de_ns(nodo)), xsd.error_log)
verificar("presentarReclamo: trae numeroPresentacion", bool(nodo.findtext(".//numeroPresentacion")))

print("== 4. Casos de error: SOAP Fault con detalle PedidoInvalido valido")
casos_error = [
    ("validarCobertura", dict(dni="11111111", numeroAfiliado="OS-9999", codigoPrestacion="CONSULTA")),
    ("autorizarPrestacion", dict(dni="11111111", numeroAfiliado="OS-9999", codigoPrestacion="CONSULTA")),
    ("presentarReclamo", dict(dni="30111222", numeroAfiliado="OS-1001", numeroAutorizacion="AUT-INEXISTENTE")),
]
for op, campos in casos_error:
    estado, resp = llamar(cuerpo(op, **campos))
    fault = hijo_del_body(resp)
    verificar("%s: HTTP 500 con Fault" % op, estado == 500 and etree.QName(fault).localname == "Fault",
              "%s %s" % (estado, etree.QName(fault).localname))
    verificar("%s: faultcode Client" % op, (fault.findtext("faultcode") or "").endswith("Client"),
              fault.findtext("faultcode"))
    detalle = fault.find("detail")
    pedido_invalido = detalle[0] if detalle is not None and len(detalle) else None
    verificar("%s: detalle PedidoInvalido valido contra el esquema" % op,
              pedido_invalido is not None and xsd.validate(sin_prefijos_de_ns(pedido_invalido)),
              xsd.error_log if pedido_invalido is not None else "sin <detail>")

print("\n%d verificaciones, %d fallas" % (pruebas, len(fallos)))
sys.exit(1 if fallos else 0)
