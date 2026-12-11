"""Small stdio peer for the IDE bridge tests."""
import json
import sys

for line in sys.stdin:
    request = json.loads(line)
    if "id" not in request:
        continue
    params = request.get("params", {})
    method = request["method"]
    if method == "initialize":
        result = {"protocolVersion": request["params"]["protocolVersion"], "capabilities": {"tools": {}},
                  "serverInfo": {"name": "fixture", "version": "1"}}
    elif method == "tools/list":
        result = {"tools": []}
        if params.get("cursor") == "second":
            result["tools"].append({"name": "echo", "description": "Echo text",
                                    "inputSchema": {"type": "object", "properties": {"text": {"type": "string"}},
                                                    "required": ["text"]}})
        else:
            result["nextCursor"] = "second"
    elif method == "tools/call":
        data = params["arguments"]
        result = {"content": [{"type": "text", "text": data["text"]}], "structuredContent": data,
                  "isError": data["text"] == "fail"}
    else:
        raise ValueError(method)
    print(json.dumps({"jsonrpc": "2.0", "id": request["id"], "result": result}), flush=True)
