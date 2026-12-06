# Compilation du client C++ : necessite omniORB (Debian/Ubuntu : sudo apt install g++ make omniidl libomniorb4-dev)
IDL = ../idl/EventMaster.idl
CXXFLAGS += -O1 -Wall $(shell pkg-config --cflags omniORB4)
LDLIBS += $(shell pkg-config --libs omniORB4)

em_client: client.o EventMasterSK.o
	$(CXX) -o $@ $^ $(LDLIBS)

EventMaster.hh EventMasterSK.cc: $(IDL)
	omniidl -bcxx $(IDL)

client.o: EventMaster.hh

clean:
	rm -f em_client *.o EventMaster.hh EventMasterSK.cc
